package app.ninesevennine.twofactorauthenticator.features.whatsnew

import android.content.Context

class WhatsNewStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun readVersion(): String? = prefs.getString(KEY_VERSION, null)

    fun writeVersion(version: String) {
        prefs.edit().putString(KEY_VERSION, version).apply()
    }

    companion object {
        // Separate from config.xml so it stays out of cloud backup and device transfer.
        const val PREFS_NAME = "whats_new"
        private const val KEY_VERSION = "last_version"
    }
}
