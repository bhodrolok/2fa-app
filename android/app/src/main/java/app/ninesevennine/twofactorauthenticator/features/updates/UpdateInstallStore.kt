package app.ninesevennine.twofactorauthenticator.features.updates

import android.content.Context

internal data class PendingUpdateInstall(
    val requestId: String,
    val versionName: String,
    val requestedAtMillis: Long,
    val installerLaunched: Boolean,
    val taskId: Int? = null,
)

internal object UpdateInstallStore {
    private const val PREFS_NAME = "ota_update_install"
    private const val KEY_REQUEST_ID = "request_id"
    private const val KEY_VERSION_NAME = "version_name"
    private const val KEY_REQUESTED_AT_MS = "requested_at_ms"
    private const val KEY_INSTALLER_LAUNCHED = "installer_launched"
    private const val KEY_TASK_ID = "task_id"

    fun writePending(
        context: Context,
        requestId: String,
        versionName: String,
        requestedAtMillis: Long,
    ): Boolean = write(
        context = context,
        requestId = requestId,
        versionName = versionName,
        requestedAtMillis = requestedAtMillis,
        installerLaunched = false,
    )

    fun markInstallerLaunched(context: Context, requestId: String): Boolean {
        val pending = read(context) ?: return false
        if (pending.requestId != requestId || pending.installerLaunched) return false
        return write(
            context = context,
            requestId = pending.requestId,
            versionName = pending.versionName,
            requestedAtMillis = pending.requestedAtMillis,
            installerLaunched = true,
            taskId = pending.taskId,
        )
    }

    fun recordTaskId(context: Context, requestId: String, taskId: Int): Boolean {
        if (taskId <= 0) return false
        val pending = read(context) ?: return false
        if (pending.requestId != requestId) return false
        if (pending.taskId == taskId) return true
        return write(
            context = context,
            requestId = pending.requestId,
            versionName = pending.versionName,
            requestedAtMillis = pending.requestedAtMillis,
            installerLaunched = pending.installerLaunched,
            taskId = taskId,
        )
    }

    fun read(context: Context): PendingUpdateInstall? {
        return runCatching {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val requestId = prefs.getString(KEY_REQUEST_ID, null) ?: return null
            val versionName = prefs.getString(KEY_VERSION_NAME, null) ?: return null
            val requestedAtMillis = prefs.getLong(KEY_REQUESTED_AT_MS, -1L)
            if (requestedAtMillis <= 0L) return null
            val taskId = prefs.getInt(KEY_TASK_ID, -1).takeIf { it > 0 }
            PendingUpdateInstall(
                requestId = requestId,
                versionName = versionName,
                requestedAtMillis = requestedAtMillis,
                installerLaunched = prefs.getBoolean(KEY_INSTALLER_LAUNCHED, false),
                taskId = taskId,
            )
        }.getOrNull()
    }

    fun isCurrent(context: Context, requestId: String?): Boolean {
        if (requestId == null) return false
        return read(context)?.requestId == requestId
    }

    fun clearForRequest(context: Context, requestId: String?): Boolean {
        if (requestId == null) return false
        return runCatching {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (prefs.getString(KEY_REQUEST_ID, null) != requestId) return false
            prefs.edit().clear().commit()
        }.getOrDefault(false)
    }

    private fun write(
        context: Context,
        requestId: String,
        versionName: String,
        requestedAtMillis: Long,
        installerLaunched: Boolean,
        taskId: Int? = null,
    ): Boolean = runCatching {
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_REQUEST_ID, requestId)
            .putString(KEY_VERSION_NAME, versionName)
            .putLong(KEY_REQUESTED_AT_MS, requestedAtMillis)
            .putBoolean(KEY_INSTALLER_LAUNCHED, installerLaunched)
        if (taskId != null) {
            editor.putInt(KEY_TASK_ID, taskId)
        } else {
            editor.remove(KEY_TASK_ID)
        }
        editor.commit()
    }.getOrDefault(false)
}
