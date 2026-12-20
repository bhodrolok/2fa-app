package app.ninesevennine.twofactorauthenticator.features.updates

import android.content.Context
import android.content.Intent
import android.util.Log
import app.ninesevennine.twofactorauthenticator.BuildConfig
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface UpdateInstallVerification {
    data class Ready(val apkFile: File) : UpdateInstallVerification
    data class Failed(val message: String) : UpdateInstallVerification
}

/**
 * Manual in-app OTA update coordinator.
 *
 * Nothing runs at construction or when the About/Settings UI opens. The UI
 * calls [checkForUpdates] only after an explicit user action, then
 * [downloadAndVerify], and finally [requestInstall].
 */
object UpdateManager {
    private const val TAG = "UpdateManager"

    private const val MAX_APK_BYTES = 300L * 1024 * 1024
    private const val MAX_CHECKSUM_BYTES = 4 * 1024
    private const val MAX_ERROR_LENGTH = 240
    private const val COMPLETE_PROGRESS = 100
    private const val NO_PENDING_INSTALL = 0L

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val operationMutex = Mutex()
    private val installLock = Any()
    private var nextInstallToken = NO_PENDING_INSTALL
    private var pendingInstallToken = NO_PENDING_INSTALL
    private var pendingInstallRequestId: String? = null
    private var pendingInstallStartedAtMillis = 0L

    /** Resets UI state to idle without performing any network request. */
    fun reset() {
        _state.value = UpdateState.Idle
    }

    /**
     * Manually query GitHub Releases for the latest eligible release newer
     * than the installed version. Prereleases are ignored unless
     * [includePrereleases] is explicitly enabled by the user.
     */
    suspend fun checkForUpdates(
        context: Context,
        includePrereleases: Boolean = false,
    ): UpdateState = operationMutex.withLock {
        if (hasPendingInstall(context)) return@withLock _state.value
        withContext(Dispatchers.IO) {
            _state.value = UpdateState.Checking
            try {
                val releases = UpdateNetwork.fetchReleases()
                val next = ReleaseSelector.selectUpdate(
                    installedVersionName = BuildConfig.VERSION_NAME,
                    releases = releases,
                    includePrereleases = includePrereleases,
                )
                _state.value = next
                next
            } catch (e: CancellationException) {
                _state.value = UpdateState.Idle
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "checkForUpdates failed", e)
                val error = UpdateState.Error(describeError(e, "Update check failed"))
                _state.value = error
                error
            }
        }
    }

    /**
     * Download the APK and checksum asset, verify SHA-256 and the pinned
     * release signing certificate, then publish [UpdateState.ReadyToInstall].
     * Any checksum, signature or metadata failure deletes the download.
     */
    suspend fun downloadAndVerify(
        context: Context,
        available: UpdateState.Available? = null,
    ): UpdateState = operationMutex.withLock {
        if (hasPendingInstall(context)) return@withLock _state.value
        withContext(Dispatchers.IO) {
            val target = available ?: (_state.value as? UpdateState.Available)
            if (target == null) {
                val error = UpdateState.Error("No update available to download")
                _state.value = error
                return@withContext error
            }

            _state.value = UpdateState.Downloading(0)
            val filesToCleanOnFailure = mutableListOf<File>()
            try {
                validateReleaseTarget(target)

                val updatesDir = updatesDirectory(context)
                if (!updatesDir.exists() && !updatesDir.mkdirs()) {
                    throw UpdateException("Unable to create updates directory")
                }
                clearUpdatesDirectory(updatesDir)

                val apkName = ReleaseMetadata.apkAssetName(target.versionName)
                val checksumName = ReleaseMetadata.checksumAssetName(target.versionName)
                val finalApk = File(updatesDir, apkName)
                val partApk = File(updatesDir, "$apkName.part")
                filesToCleanOnFailure += partApk
                filesToCleanOnFailure += finalApk

                UpdateNetwork.downloadReleaseAsset(
                    url = target.downloadUrl,
                    versionName = target.versionName,
                    assetName = apkName,
                    destination = partApk,
                    maxBytes = MAX_APK_BYTES,
                ) { progress ->
                    _state.value = UpdateState.Downloading(
                        progress.coerceIn(0, COMPLETE_PROGRESS)
                    )
                }
                _state.value = UpdateState.Downloading(COMPLETE_PROGRESS)

                val checksumContent = UpdateNetwork.fetchReleaseText(
                    url = target.sha256Url,
                    versionName = target.versionName,
                    assetName = checksumName,
                    maxBytes = MAX_CHECKSUM_BYTES,
                )
                when (
                    val checksumResult = UpdateVerifier.verifyChecksum(
                        apkFile = partApk,
                        sha256FileContent = checksumContent,
                        expectedApkFileName = apkName,
                    )
                ) {
                    VerificationResult.Valid -> Unit
                    is VerificationResult.Invalid -> throw UpdateException(checksumResult.reason)
                }

                if (finalApk.exists() && !finalApk.delete()) {
                    throw UpdateException("Unable to replace previous update download")
                }
                if (!partApk.renameTo(finalApk)) {
                    partApk.copyTo(finalApk, overwrite = true)
                    partApk.delete()
                }

                when (
                    val signatureResult = ApkSignatureVerifier.verify(
                        context = context,
                        apkFile = finalApk,
                        expectedVersionName = target.versionName,
                    )
                ) {
                    VerificationResult.Valid -> Unit
                    is VerificationResult.Invalid -> throw UpdateException(signatureResult.reason)
                }

                val ready = UpdateState.ReadyToInstall(
                    apkPath = finalApk.absolutePath,
                    versionName = target.versionName,
                )
                _state.value = ready
                ready
            } catch (e: CancellationException) {
                cleanupFiles(filesToCleanOnFailure)
                _state.value = UpdateState.Idle
                throw e
            } catch (e: Exception) {
                cleanupFiles(filesToCleanOnFailure)
                Log.e(TAG, "downloadAndVerify failed", e)
                val error = UpdateState.Error(describeError(e, "Update download failed"))
                _state.value = error
                error
            }
        }
    }

    /**
     * Reserve the single pending install and persist its private handoff
     * metadata before the foreground install activity is opened. Verification
     * stays in the activity so the loading screen appears immediately after
     * the user taps Install.
     */
    fun requestInstall(context: Context): InstallLaunchResult {
        reconcilePendingInstall(context)
        val ready = _state.value as? UpdateState.ReadyToInstall
            ?: return InstallLaunchResult.Failed("No verified update is ready to install")
        if (!ApkInstaller.hasInstallPermission(context)) {
            return InstallLaunchResult.NeedsInstallPermission
        }

        val token = ++nextInstallToken
        val requestId = UUID.randomUUID().toString()
        val requestedAt = System.currentTimeMillis()
        if (!beginPendingInstall(token, requestId, requestedAt)) {
            return InstallLaunchResult.Failed("An update installation is already pending")
        }
        UpdateRelaunchStore.clear(context)
        if (!UpdateInstallStore.writePending(
                context,
                requestId,
                ready.versionName,
                requestedAt,
            )
        ) {
            clearPendingInstall(token)
            UpdateRelaunchStore.clear(context)
            val message = "Unable to prepare update installation"
            _state.value = UpdateState.Error(message)
            return InstallLaunchResult.Failed(message)
        }
        return InstallLaunchResult.Started
    }

    fun installActivityIntent(context: Context): Intent =
        Intent(context, UpdateInstallActivity::class.java)

    fun abortInstallLaunch(context: Context, message: String) {
        val requestId = synchronized(installLock) { pendingInstallRequestId }
        if (requestId != null && !isCurrentPendingRequest(context, requestId)) return
        if (requestId != null) UpdateInstallStore.clearForRequest(context, requestId)
        UpdateRelaunchStore.clear(context)
        synchronized(installLock) {
            pendingInstallToken = NO_PENDING_INSTALL
            pendingInstallRequestId = null
            pendingInstallStartedAtMillis = 0L
        }
        _state.value = UpdateState.Error(message)
    }

    fun onInstallSucceeded(context: Context, requestId: String) {
        if (!isCurrentPendingRequest(context, requestId)) return
        UpdateInstallStore.clearForRequest(context, requestId)
        synchronized(installLock) {
            if (pendingInstallRequestId != null && pendingInstallRequestId != requestId) return
            pendingInstallToken = NO_PENDING_INSTALL
            pendingInstallRequestId = null
            pendingInstallStartedAtMillis = 0L
            _state.value = UpdateState.Idle
        }
    }

    fun onInstallCancelled(context: Context, requestId: String, versionName: String?) {
        if (!isCurrentPendingRequest(context, requestId)) return
        UpdateInstallStore.clearForRequest(context, requestId)
        UpdateRelaunchStore.clear(context)
        synchronized(installLock) {
            if (pendingInstallRequestId != null && pendingInstallRequestId != requestId) return
            pendingInstallToken = NO_PENDING_INSTALL
            pendingInstallRequestId = null
            pendingInstallStartedAtMillis = 0L
            val current = _state.value
            val ready = versionName?.let { readyStateFromDisk(context, it) }
            if (ready != null) {
                if (current !is UpdateState.ReadyToInstall || current.versionName != ready.versionName) {
                    _state.value = ready
                }
            } else if (current is UpdateState.ReadyToInstall && current.versionName == versionName) {
                _state.value = UpdateState.Idle
            }
        }
    }

    fun onInstallFailed(context: Context, requestId: String, message: String) {
        if (!isCurrentPendingRequest(context, requestId)) return
        UpdateInstallStore.clearForRequest(context, requestId)
        UpdateRelaunchStore.clear(context)
        synchronized(installLock) {
            if (pendingInstallRequestId != null && pendingInstallRequestId != requestId) return
            pendingInstallToken = NO_PENDING_INSTALL
            pendingInstallRequestId = null
            pendingInstallStartedAtMillis = 0L
        }
        _state.value = UpdateState.Error(message)
    }

    /**
     * Reconciles a pending install using the install task ID persisted by the
     * foreground activity and the app tasks that still exist. A confirmed-live
     * task keeps its reservation until completion or task removal; a confirmed
     * missing task clears immediately. Unknown/missing task state falls back to
     * the bounded pending timeout.
     */
    internal fun reconcilePendingInstall(context: Context): PendingInstallReconciliation {
        val nowMillis = System.currentTimeMillis()
        val pending = UpdateInstallStore.read(context)
        if (pending == null) {
            val staleMemory = synchronized(installLock) {
                pendingInstallToken != NO_PENDING_INSTALL &&
                    UpdateInstallPolicy.shouldExpirePendingInstall(
                        reconciliation = PendingInstallReconciliation.Unknown,
                        startedAtMillis = pendingInstallStartedAtMillis,
                        nowMillis = nowMillis,
                    )
            }
            if (staleMemory) {
                synchronized(installLock) {
                    pendingInstallToken = NO_PENDING_INSTALL
                    pendingInstallRequestId = null
                    pendingInstallStartedAtMillis = 0L
                }
                return PendingInstallReconciliation.Clear
            }
            return PendingInstallReconciliation.Unknown
        }

        val taskReconciliation = UpdateInstallPolicy.reconcilePendingTask(
            persistedTaskId = pending.taskId,
            activeTaskIds = UpdateTaskTracker.activeTaskIds(context),
        )
        if (taskReconciliation == PendingInstallReconciliation.Unknown) {
            if (!UpdateInstallPolicy.shouldExpirePendingInstall(
                    reconciliation = PendingInstallReconciliation.Unknown,
                    startedAtMillis = pending.requestedAtMillis,
                    nowMillis = nowMillis,
                )
            ) {
                ensurePendingReservation(pending)
                return PendingInstallReconciliation.Unknown
            }
        } else if (taskReconciliation == PendingInstallReconciliation.Keep) {
            ensurePendingReservation(pending)
            return PendingInstallReconciliation.Keep
        }

        val mismatchedRequest = synchronized(installLock) {
            if (pendingInstallToken != NO_PENDING_INSTALL &&
                pendingInstallRequestId != null &&
                pendingInstallRequestId != pending.requestId
            ) {
                true
            } else {
                pendingInstallToken = NO_PENDING_INSTALL
                pendingInstallRequestId = null
                pendingInstallStartedAtMillis = 0L
                false
            }
        }
        if (mismatchedRequest) return PendingInstallReconciliation.Unknown
        UpdateInstallStore.clearForRequest(context, pending.requestId)
        val marker = UpdateRelaunchStore.read(context)
        if (marker != null &&
            marker.packageName == context.packageName &&
            marker.versionName == pending.versionName
        ) {
            UpdateRelaunchStore.clear(context)
        }
        val ready = readyStateFromDisk(context, pending.versionName)
        if (ready != null) {
            _state.value = ready
        } else if ((_state.value as? UpdateState.ReadyToInstall)?.versionName == pending.versionName) {
            _state.value = UpdateState.Idle
        }
        return PendingInstallReconciliation.Clear
    }

    private fun ensurePendingReservation(pending: PendingUpdateInstall) {
        synchronized(installLock) {
            if (pendingInstallToken == NO_PENDING_INSTALL) {
                pendingInstallToken = ++nextInstallToken
                pendingInstallRequestId = pending.requestId
                pendingInstallStartedAtMillis = pending.requestedAtMillis
            }
        }
    }

    /**
     * Re-verify the private update APK before handing it to the system
     * installer. The path is derived only from the private pending request;
     * package name, version, version code and pinned signing certificate are
     * checked again here.
     */
    suspend fun verifyPendingInstall(
        context: Context,
        versionName: String,
    ): UpdateInstallVerification = operationMutex.withLock {
        withContext(Dispatchers.IO) {
            val target = SemVer.parse(versionName)
                ?: return@withContext UpdateInstallVerification.Failed(
                    "Update version is invalid"
                )
            val updatesDir = try {
                updatesDirectory(context).canonicalFile
            } catch (e: Exception) {
                return@withContext UpdateInstallVerification.Failed(
                    "Unable to resolve updates directory"
                )
            }
            val apkName = ReleaseMetadata.apkAssetName(target.versionName)
            val apkFile = try {
                File(updatesDir, apkName).canonicalFile
            } catch (e: Exception) {
                return@withContext UpdateInstallVerification.Failed(
                    "Unable to resolve update APK path"
                )
            }
            if (apkFile.parentFile != updatesDir || apkFile.name != apkName) {
                return@withContext UpdateInstallVerification.Failed(
                    "Update APK is outside the updates directory"
                )
            }
            if (!apkFile.isFile) {
                return@withContext UpdateInstallVerification.Failed(
                    "Update APK file is missing"
                )
            }
            if (apkFile.length() <= 0L) {
                return@withContext UpdateInstallVerification.Failed(
                    "Update APK file is empty"
                )
            }
            if (apkFile.length() > MAX_APK_BYTES) {
                return@withContext UpdateInstallVerification.Failed(
                    "Update APK file is too large"
                )
            }
            when (
                val verification = ApkSignatureVerifier.verify(
                    context = context,
                    apkFile = apkFile,
                    expectedVersionName = target.versionName,
                )
            ) {
                VerificationResult.Valid -> UpdateInstallVerification.Ready(apkFile)
                is VerificationResult.Invalid -> UpdateInstallVerification.Failed(
                    "Update verification failed: ${verification.reason}"
                )
            }
        }
    }

    /** True when this app may request package installation. */
    fun hasInstallPermission(context: Context): Boolean =
        ApkInstaller.hasInstallPermission(context)

    /** Settings intent for granting "install unknown apps" to this app. */
    fun installPermissionSettingsIntent(context: Context): Intent =
        ApkInstaller.unknownSourcesSettingsIntent(context)

    private fun hasPendingInstall(context: Context): Boolean {
        reconcilePendingInstall(context)
        return synchronized(installLock) {
            pendingInstallToken != NO_PENDING_INSTALL
        }
    }

    private fun beginPendingInstall(
        token: Long,
        requestId: String,
        nowMillis: Long,
    ): Boolean = synchronized(installLock) {
        if (pendingInstallToken != NO_PENDING_INSTALL) {
            false
        } else {
            pendingInstallToken = token
            pendingInstallRequestId = requestId
            pendingInstallStartedAtMillis = nowMillis
            true
        }
    }

    private fun clearPendingInstall(token: Long) {
        synchronized(installLock) {
            if (pendingInstallToken == token) {
                pendingInstallToken = NO_PENDING_INSTALL
                pendingInstallRequestId = null
                pendingInstallStartedAtMillis = 0L
            }
        }
    }

    private fun isCurrentPendingRequest(context: Context, requestId: String): Boolean {
        val memoryMatches = synchronized(installLock) {
            pendingInstallRequestId == null || pendingInstallRequestId == requestId
        }
        return memoryMatches && UpdateInstallStore.isCurrent(context, requestId)
    }

    private fun readyStateFromDisk(
        context: Context,
        versionName: String,
    ): UpdateState.ReadyToInstall? {
        val version = SemVer.parse(versionName) ?: return null
        if (!UpdateInstallPolicy.canRestoreReadyVersion(versionName, BuildConfig.VERSION_NAME)) {
            return null
        }
        return runCatching {
            val updatesDir = updatesDirectory(context).canonicalFile
            val apkName = ReleaseMetadata.apkAssetName(version.versionName)
            val apkFile = File(updatesDir, apkName).canonicalFile
            if (apkFile.parentFile != updatesDir || apkFile.name != apkName) {
                null
            } else if (!apkFile.isFile) {
                null
            } else {
                UpdateState.ReadyToInstall(apkFile.absolutePath, version.versionName)
            }
        }.getOrNull()
    }

    private fun validateReleaseTarget(target: UpdateState.Available) {
        val version = SemVer.parse(target.versionName)
        if (version == null || version.versionName != target.versionName) {
            throw UpdateException("Invalid update version metadata")
        }
        val apkName = ReleaseMetadata.apkAssetName(version.versionName)
        val checksumName = ReleaseMetadata.checksumAssetName(version.versionName)
        if (!UpdateUrlPolicy.isAllowedReleaseAssetUrl(
                target.downloadUrl,
                version.versionName,
                apkName,
            )
        ) {
            throw UpdateException("Update APK URL is not an allowed GitHub release asset")
        }
        if (!UpdateUrlPolicy.isAllowedReleaseAssetUrl(
                target.sha256Url,
                version.versionName,
                checksumName,
            )
        ) {
            throw UpdateException("Update checksum URL is not an allowed GitHub release asset")
        }
    }

    private fun updatesDirectory(context: Context): File =
        File(context.filesDir, UpdateConfig.UPDATES_DIRECTORY)

    private fun clearUpdatesDirectory(directory: File) {
        directory.listFiles()?.forEach { child ->
            if (child.isFile) {
                child.delete()
            }
        }
    }

    private fun cleanupFiles(files: List<File>) {
        files.forEach { file ->
            try {
                if (file.exists()) file.delete()
            } catch (_: Exception) {
                // Best effort cleanup only.
            }
        }
    }

    private fun describeError(e: Exception, fallback: String): String {
        val message = e.message?.trim().orEmpty()
        if (message.isEmpty()) return fallback
        return message.take(MAX_ERROR_LENGTH)
    }
}
