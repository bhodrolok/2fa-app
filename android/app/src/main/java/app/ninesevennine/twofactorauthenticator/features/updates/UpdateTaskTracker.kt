package app.ninesevennine.twofactorauthenticator.features.updates

import android.app.ActivityManager
import android.content.Context

internal object UpdateTaskTracker {
    @Suppress("DEPRECATION")
    fun activeTaskIds(context: Context): Set<Int>? = runCatching {
        val activityManager = context.getSystemService(ActivityManager::class.java)
            ?: return@runCatching null
        activityManager.appTasks.map { it.taskInfo.taskId }.toSet()
    }.getOrNull()
}
