package app.ninesevennine.twofactorauthenticator.features.updates

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File

sealed interface InstallLaunchResult {
    data object Started : InstallLaunchResult
    data object NeedsInstallPermission : InstallLaunchResult
    data class Failed(val message: String) : InstallLaunchResult
}

sealed interface InstallerIntentResult {
    data class Ready(val intent: Intent, val uri: Uri) : InstallerIntentResult
    data class Failed(val message: String) : InstallerIntentResult
}

object ApkInstaller {
    private const val APK_MIME_TYPE = "application/vnd.android.package-archive"

    fun hasInstallPermission(context: Context): Boolean =
        context.packageManager.canRequestPackageInstalls()

    fun unknownSourcesSettingsIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun fileProviderAuthority(context: Context): String =
        "${context.packageName}.updates.fileprovider"

    /**
     * Builds an explicit intent for the system package installer with a
     * read-only grant for the single private update APK.
     */
    fun buildInstallerIntent(context: Context, apkFile: File): InstallerIntentResult {
        val uri = try {
            FileProvider.getUriForFile(
                context,
                fileProviderAuthority(context),
                apkFile,
            )
        } catch (e: Exception) {
            return InstallerIntentResult.Failed("Unable to expose update package for installation")
        }

        // No FLAG_ACTIVITY_NEW_TASK: the installer result must return to this activity.
        val intent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
            setDataAndType(uri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra(Intent.EXTRA_RETURN_RESULT, true)
        }
        val installer = resolveTrustedInstaller(context, intent)
            ?: return InstallerIntentResult.Failed(
                "No trusted system package installer is available"
            )

        intent.component = ComponentName(
            installer.activityInfo.packageName,
            installer.activityInfo.name,
        )
        return InstallerIntentResult.Ready(intent, uri)
    }

    fun trustedInstallerPackage(context: Context): String? {
        val resolutionIntent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
            setDataAndType(
                Uri.parse("content://${fileProviderAuthority(context)}/ota_updates/update.apk"),
                APK_MIME_TYPE,
            )
        }
        return resolveTrustedInstaller(context, resolutionIntent)?.activityInfo?.packageName
    }

    fun revokeReadPermission(context: Context, uri: Uri) {
        runCatching {
            context.revokeUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun resolveTrustedInstaller(context: Context, intent: Intent): ResolveInfo? {
        val packageManager = context.packageManager
        return queryInstallerActivities(packageManager, intent).firstOrNull { info ->
            val activityInfo = info.activityInfo ?: return@firstOrNull false
            if (activityInfo.packageName == context.packageName) return@firstOrNull false
            val appInfo = activityInfo.applicationInfo ?: return@firstOrNull false
            UpdateInstallPolicy.isTrustedSystemInstaller(appInfo.flags)
        }
    }

    private fun queryInstallerActivities(
        packageManager: PackageManager,
        intent: Intent,
    ): List<ResolveInfo> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }
    }
}
