package app.ninesevennine.twofactorauthenticator.features.updates

import android.content.Context
import android.content.Intent
import android.util.Log
import app.ninesevennine.twofactorauthenticator.BuildConfig
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Manual in-app OTA update coordinator.
 *
 * Nothing runs at construction or when the About/Settings UI opens. The UI
 * calls [checkForUpdates] only after an explicit user action, then
 * [downloadAndVerify], and finally [installReadyUpdate].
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
        if (hasPendingInstall()) return@withLock _state.value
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
        if (hasPendingInstall()) return@withLock _state.value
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
     * Verify and hand off a [UpdateState.ReadyToInstall] APK to the Android
     * PackageInstaller session flow. Runs on [Dispatchers.IO] under the OTA
     * operation mutex so downloads cannot modify/delete the file while its
     * bytes are copied into the installer session. The system package
     * installer owns user confirmation.
     */
    suspend fun installReadyUpdate(
        context: Context,
        ready: UpdateState.ReadyToInstall? = null,
    ): InstallLaunchResult = operationMutex.withLock {
        if (hasPendingInstall()) {
            return@withLock InstallLaunchResult.Failed(
                "An update installation is already pending"
            )
        }
        val token = ++nextInstallToken
        var committed = false
        try {
            withContext(Dispatchers.IO) {
                val target = ready ?: (_state.value as? UpdateState.ReadyToInstall)
                if (target == null) {
                    return@withContext InstallLaunchResult.Failed(
                        "No verified update is ready to install"
                    )
                }

                val updatesDir = try {
                    updatesDirectory(context).canonicalFile
                } catch (e: Exception) {
                    return@withContext InstallLaunchResult.Failed(
                        "Unable to resolve updates directory"
                    )
                }
                val apkFile = try {
                    File(target.apkPath).canonicalFile
                } catch (e: Exception) {
                    return@withContext InstallLaunchResult.Failed(
                        "Unable to resolve update APK path"
                    )
                }

                if (apkFile.parentFile != updatesDir) {
                    val message = "Update APK is outside the updates directory"
                    _state.value = UpdateState.Error(message)
                    return@withContext InstallLaunchResult.Failed(message)
                }
                if (!apkFile.isFile) {
                    val message = "Update APK file is missing"
                    _state.value = UpdateState.Error(message)
                    return@withContext InstallLaunchResult.Failed(message)
                }

                when (
                    val verification = ApkSignatureVerifier.verify(
                        context = context,
                        apkFile = apkFile,
                        expectedVersionName = target.versionName,
                    )
                ) {
                    VerificationResult.Valid -> Unit
                    is VerificationResult.Invalid -> {
                        val message = "Update verification failed: ${verification.reason}"
                        _state.value = UpdateState.Error(message)
                        return@withContext InstallLaunchResult.Failed(message)
                    }
                }

                if (!beginPendingInstall(token)) {
                    return@withContext InstallLaunchResult.Failed(
                        "An update installation is already pending"
                    )
                }

                val result = ApkInstaller.install(
                    context = context.applicationContext,
                    apkFile = apkFile,
                    targetVersionName = target.versionName,
                    onCommitted = { committed = true },
                    onSuccess = {
                        completePendingInstall(token, UpdateState.Idle)
                    },
                    onFailure = { message ->
                        completePendingInstall(
                            token,
                            UpdateState.Error("Update install failed: $message"),
                        )
                    },
                )
                when (result) {
                    InstallLaunchResult.Started -> result
                    InstallLaunchResult.NeedsInstallPermission -> {
                        clearPendingInstall(token)
                        result
                    }
                    is InstallLaunchResult.Failed -> {
                        completePendingInstall(token, UpdateState.Error(result.message))
                        result
                    }
                }
            }
        } catch (e: CancellationException) {
            if (!committed) clearPendingInstall(token)
            throw e
        } catch (e: Exception) {
            if (!committed) {
                clearPendingInstall(token)
                Log.e(TAG, "installReadyUpdate failed", e)
                val message = describeError(e, "Update install failed")
                _state.value = UpdateState.Error(message)
                InstallLaunchResult.Failed(message)
            } else {
                Log.e(TAG, "installReadyUpdate failed after commit", e)
                InstallLaunchResult.Started
            }
        }
    }

    /** True when this app may request package installation. */
    fun hasInstallPermission(context: Context): Boolean =
        ApkInstaller.hasInstallPermission(context)

    /** Settings intent for granting "install unknown apps" to this app. */
    fun installPermissionSettingsIntent(context: Context): Intent =
        ApkInstaller.unknownSourcesSettingsIntent(context)

    private fun hasPendingInstall(): Boolean = synchronized(installLock) {
        pendingInstallToken != NO_PENDING_INSTALL
    }

    private fun beginPendingInstall(token: Long): Boolean = synchronized(installLock) {
        if (pendingInstallToken != NO_PENDING_INSTALL) {
            false
        } else {
            pendingInstallToken = token
            true
        }
    }

    private fun clearPendingInstall(token: Long) {
        synchronized(installLock) {
            if (pendingInstallToken == token) {
                pendingInstallToken = NO_PENDING_INSTALL
            }
        }
    }

    private fun completePendingInstall(token: Long, terminalState: UpdateState) {
        synchronized(installLock) {
            if (pendingInstallToken == token) {
                _state.value = terminalState
                pendingInstallToken = NO_PENDING_INSTALL
            }
        }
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
