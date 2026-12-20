package app.ninesevennine.twofactorauthenticator.features.updates

import android.content.Context

internal class UpdateNotificationConsentStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun hasOffered(): Boolean = prefs.getBoolean(KEY_OFFERED, false)

    fun markOffered() {
        prefs.edit().putBoolean(KEY_OFFERED, true).apply()
    }

    companion object {
        const val PREFS_NAME = "ota_notification_consent"
        private const val KEY_OFFERED = "offered"
    }
}
