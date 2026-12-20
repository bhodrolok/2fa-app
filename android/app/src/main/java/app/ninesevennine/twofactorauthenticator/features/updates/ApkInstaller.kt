package app.ninesevennine.twofactorauthenticator.features.updates

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

sealed interface InstallLaunchResult {
    data object Started : InstallLaunchResult
    data object NeedsInstallPermission : InstallLaunchResult
    data class Failed(val message: String) : InstallLaunchResult
}

/**
 * Starts an in-place update through the Android PackageInstaller session API.
 *
 * The APK is streamed into a system-managed installer session under the OTA
 * operation lock, so the verified bytes cannot race with a download. The
 * system package installer owns the final user confirmation dialog. Updating
 * the same application ID with the same signing certificate preserves the
 * app's existing authenticator data.
 */
object ApkInstaller {
    private const val SESSION_APK_NAME = "base.apk"
    private const val COPY_BUFFER_SIZE = 64 * 1024
    private val requestCodeCounter = AtomicInteger(1000)

    fun hasInstallPermission(context: Context): Boolean =
        context.packageManager.canRequestPackageInstalls()

    fun unknownSourcesSettingsIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /**
     * Create, populate and commit a PackageInstaller session. Must be called
     * from an IO dispatcher inside the caller's OTA operation lock.
     */
    suspend fun install(
        context: Context,
        apkFile: File,
        targetVersionName: String,
        onCommitted: () -> Unit = {},
        onSuccess: () -> Unit = {},
        onFailure: (String) -> Unit = {},
    ): InstallLaunchResult {
        UpdateRelaunchStore.clear(context)
        if (!apkFile.isFile) {
            return InstallLaunchResult.Failed("Update APK file is missing")
        }
        val fileLength = apkFile.length()
        if (fileLength <= 0L) {
            return InstallLaunchResult.Failed("Update APK file is empty")
        }
        if (!hasInstallPermission(context)) {
            return InstallLaunchResult.NeedsInstallPermission
        }

        val packageInstaller = context.packageManager.packageInstaller
        var sessionId = -1
        var session: PackageInstaller.Session? = null
        var committed = false
        var receiverRef: BroadcastReceiver? = null
        var receiverRegistered = false

        try {
            val params = PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL,
            ).apply {
                setSize(fileLength)
            }
            sessionId = packageInstaller.createSession(params)
            val activeSession = packageInstaller.openSession(sessionId)
            session = activeSession

            activeSession.openWrite(SESSION_APK_NAME, 0L, fileLength).use { output ->
                FileInputStream(apkFile).use { input ->
                    val buffer = ByteArray(COPY_BUFFER_SIZE)
                    var remaining = fileLength
                    while (remaining > 0L) {
                        currentCoroutineContext().ensureActive()
                        val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                        val read = input.read(buffer, 0, toRead)
                        if (read < 0) {
                            throw IOException("Update APK ended before expected length")
                        }
                        currentCoroutineContext().ensureActive()
                        output.write(buffer, 0, read)
                        remaining -= read
                    }
                    if (input.read() != -1) {
                        throw IOException("Update APK changed size during install handoff")
                    }
                }
                activeSession.fsync(output)
            }

            val action = "${context.packageName}.updates.INSTALL_STATUS." +
                requestCodeCounter.incrementAndGet()
            val installReceiver = object : BroadcastReceiver() {
                override fun onReceive(receiverContext: Context?, intent: Intent?) {
                    if (intent == null) return
                    val status = intent.getIntExtra(
                        PackageInstaller.EXTRA_STATUS,
                        PackageInstaller.STATUS_FAILURE,
                    )
                    val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                    when (status) {
                        PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                            val confirmation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                intent.getParcelableExtra(
                                    Intent.EXTRA_INTENT,
                                    Intent::class.java,
                                )
                            } else {
                                @Suppress("DEPRECATION")
                                intent.getParcelableExtra(Intent.EXTRA_INTENT) as? Intent
                            }
                            if (confirmation == null) {
                                UpdateRelaunchStore.clear(context)
                                unregisterReceiver(context, receiverRef)
                                onFailure("Package installer did not provide a confirmation dialog")
                            } else {
                                try {
                                    context.startActivity(
                                        confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                } catch (e: Exception) {
                                    UpdateRelaunchStore.clear(context)
                                    unregisterReceiver(context, receiverRef)
                                    onFailure("Unable to show package installer confirmation")
                                }
                            }
                        }
                        PackageInstaller.STATUS_SUCCESS -> {
                            unregisterReceiver(context, receiverRef)
                            onSuccess()
                        }
                        else -> {
                            UpdateRelaunchStore.clear(context)
                            unregisterReceiver(context, receiverRef)
                            onFailure(
                                message?.takeIf { it.isNotBlank() }
                                    ?: "Package installer failed (status $status)"
                            )
                        }
                    }
                }
            }
            receiverRef = installReceiver
            ContextCompat.registerReceiver(
                context,
                installReceiver,
                IntentFilter(action),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            receiverRegistered = true

            val pendingIntent = PendingIntent.getBroadcast(
                context,
                requestCodeCounter.incrementAndGet(),
                Intent(action).setPackage(context.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )

            UpdateRelaunchStore.write(context, targetVersionName)
            activeSession.commit(pendingIntent.intentSender)
            committed = true
            onCommitted()
            return InstallLaunchResult.Started
        } catch (e: CancellationException) {
            if (!committed) {
                UpdateRelaunchStore.clear(context)
                if (sessionId >= 0) {
                    runCatching { packageInstaller.abandonSession(sessionId) }
                }
                if (receiverRegistered) {
                    unregisterReceiver(context, receiverRef)
                }
            }
            throw e
        } catch (e: Exception) {
            if (!committed) {
                UpdateRelaunchStore.clear(context)
                if (sessionId >= 0) {
                    runCatching { packageInstaller.abandonSession(sessionId) }
                }
                if (receiverRegistered) {
                    unregisterReceiver(context, receiverRef)
                }
                return InstallLaunchResult.Failed("Unable to start Android package installer")
            }
            return InstallLaunchResult.Started
        } finally {
            val activeSession = session
            if (activeSession != null) {
                runCatching { activeSession.close() }
            }
        }
    }

    private fun unregisterReceiver(context: Context, receiver: BroadcastReceiver?) {
        if (receiver == null) return
        runCatching { context.unregisterReceiver(receiver) }
    }
}
