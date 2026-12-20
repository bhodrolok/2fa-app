package app.ninesevennine.twofactorauthenticator.features.updates

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import app.ninesevennine.twofactorauthenticator.BuildConfig
import app.ninesevennine.twofactorauthenticator.Main

class UpdateRelaunchReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val replacedPackage = intent.data?.schemeSpecificPart
        if (replacedPackage != null && replacedPackage != context.packageName) return

        val appContext = context.applicationContext
        val decision = UpdateRelaunchPolicy.decide(
            packageName = appContext.packageName,
            installedVersionName = BuildConfig.VERSION_NAME,
            marker = UpdateRelaunchStore.read(appContext),
            initiatingPackageName = readInitiatingPackageName(appContext),
            lastUpdateTimeMillis = readLastUpdateTimeMillis(appContext),
            nowMillis = System.currentTimeMillis(),
        )
        UpdateRelaunchStore.clear(appContext)
        if (decision == UpdateRelaunchDecision.DoNotLaunch) return
        UpdateNotification.notifyUpdateInstalled(
            context = appContext,
            versionName = BuildConfig.VERSION_NAME,
            decision = decision,
        )
        launchMain(appContext)
    }

    private fun readInitiatingPackageName(context: Context): String? = runCatching {
        context.packageManager.getInstallSourceInfo(context.packageName).initiatingPackageName
    }.getOrNull()

    private fun readLastUpdateTimeMillis(context: Context): Long? = runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        info.lastUpdateTime
    }.getOrNull()

    private fun launchMain(context: Context) {
        val launchIntent = Intent(context, Main::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        try {
            context.startActivity(launchIntent)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to relaunch after in-app update", e)
        }
    }

    private companion object {
        const val TAG = "UpdateRelaunchReceiver"
    }
}
