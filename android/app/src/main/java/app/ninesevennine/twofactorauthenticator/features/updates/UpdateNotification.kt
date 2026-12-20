package app.ninesevennine.twofactorauthenticator.features.updates

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.ninesevennine.twofactorauthenticator.Main
import app.ninesevennine.twofactorauthenticator.R
import java.util.concurrent.atomic.AtomicBoolean

internal object UpdateNotification {
    private const val TAG = "UpdateNotification"
    private const val NOTIFICATION_ID = 1001
    private const val REQUEST_CODE = 1001

    private val mainForeground = AtomicBoolean(false)

    fun onMainResumed(context: Context) {
        mainForeground.set(true)
        cancel(context)
    }

    fun onMainStopped() {
        mainForeground.set(false)
    }

    fun notifyUpdateInstalled(
        context: Context,
        versionName: String,
        decision: UpdateRelaunchDecision,
    ) {
        runCatching {
            showUpdateInstalled(context, versionName, decision)
        }.onFailure { error ->
            Log.w(TAG, "Unable to show update notification", error)
        }
    }

    fun cancel(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        }
    }

    private fun showUpdateInstalled(
        context: Context,
        versionName: String,
        decision: UpdateRelaunchDecision,
    ) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val notificationManagerCompat = NotificationManagerCompat.from(context)
        val hasPostNotificationsPermission =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
        val channel = manager.getNotificationChannel(UpdateNotificationPolicy.CHANNEL_ID)
        val shouldNotify = UpdateNotificationPolicy.shouldNotify(
            decision = decision,
            isMainForeground = mainForeground.get(),
            sdkInt = Build.VERSION.SDK_INT,
            hasPostNotificationsPermission = hasPostNotificationsPermission,
            notificationsEnabled = notificationManagerCompat.areNotificationsEnabled(),
            channelDisabled = channel?.importance == NotificationManager.IMPORTANCE_NONE,
        )
        if (!shouldNotify) return

        val notificationChannel = NotificationChannel(
            UpdateNotificationPolicy.CHANNEL_ID,
            context.getString(R.string.update_notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        manager.createNotificationChannel(notificationChannel)

        val notification = NotificationCompat.Builder(
            context,
            UpdateNotificationPolicy.CHANNEL_ID,
        )
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(context.getString(R.string.update_notification_title))
            .setContentText(
                context.getString(R.string.update_notification_body, versionName),
            )
            .setContentIntent(launchMainPendingIntent(context))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setSilent(true)
            .setOngoing(false)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()

        notificationManagerCompat.notify(NOTIFICATION_ID, notification)
    }

    private fun launchMainPendingIntent(context: Context): PendingIntent {
        val launchIntent = Intent(context, Main::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context,
            REQUEST_CODE,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
