package app.ninesevennine.twofactorauthenticator.features.updates

internal object UpdateNotificationPolicy {
    const val CHANNEL_ID = "ota_updates"
    const val POST_NOTIFICATIONS_SDK = 33

    fun shouldNotify(
        decision: UpdateRelaunchDecision,
        isMainForeground: Boolean,
        sdkInt: Int,
        hasPostNotificationsPermission: Boolean,
        notificationsEnabled: Boolean,
        channelDisabled: Boolean,
    ): Boolean {
        if (decision == UpdateRelaunchDecision.DoNotLaunch) return false
        if (isMainForeground) return false
        if (sdkInt >= POST_NOTIFICATIONS_SDK && !hasPostNotificationsPermission) return false
        if (!notificationsEnabled) return false
        if (channelDisabled) return false
        return true
    }
}
