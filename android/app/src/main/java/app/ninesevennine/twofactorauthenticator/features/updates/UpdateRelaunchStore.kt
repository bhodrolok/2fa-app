package app.ninesevennine.twofactorauthenticator.features.updates

import android.content.Context

internal data class UpdateRelaunchMarker(
    val packageName: String,
    val versionName: String,
    val initiatedAtMillis: Long,
)

internal object UpdateRelaunchStore {
    private const val PREFS_NAME = "ota_update_relaunch"
    private const val KEY_PACKAGE_NAME = "package_name"
    private const val KEY_VERSION_NAME = "version_name"
    private const val KEY_INITIATED_AT_MS = "initiated_at_ms"

    fun write(context: Context, versionName: String) {
        runCatching {
            // Synchronous commit: package replacement can kill this process immediately after.
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_PACKAGE_NAME, context.packageName)
                .putString(KEY_VERSION_NAME, versionName)
                .putLong(KEY_INITIATED_AT_MS, System.currentTimeMillis())
                .commit()
        }
    }

    fun read(context: Context): UpdateRelaunchMarker? {
        return runCatching {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val packageName = prefs.getString(KEY_PACKAGE_NAME, null) ?: return null
            val versionName = prefs.getString(KEY_VERSION_NAME, null) ?: return null
            val initiatedAtMillis = prefs.getLong(KEY_INITIATED_AT_MS, -1L)
            if (initiatedAtMillis <= 0L) return null
            UpdateRelaunchMarker(packageName, versionName, initiatedAtMillis)
        }.getOrNull()
    }

    fun clear(context: Context) {
        runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit()
        }
    }
}
