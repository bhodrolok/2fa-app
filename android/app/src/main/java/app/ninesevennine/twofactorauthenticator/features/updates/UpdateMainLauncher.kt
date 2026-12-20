package app.ninesevennine.twofactorauthenticator.features.updates

import android.content.Context
import android.content.Intent
import android.util.Log
import app.ninesevennine.twofactorauthenticator.Main

internal object UpdateMainLauncher {
    private const val TAG = "UpdateMainLauncher"

    fun intent(context: Context): Intent =
        Intent(context, Main::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

    fun launch(context: Context): Boolean = try {
        context.startActivity(intent(context))
        true
    } catch (e: Exception) {
        Log.w(TAG, "Unable to open Main", e)
        false
    }
}
