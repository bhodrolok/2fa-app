package app.ninesevennine.twofactorauthenticator.features.updates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateNotificationPolicyTest {
    @Test
    fun notifiesAfterEligibleSelfUpdateWhenAllowed() {
        val markerDecision = UpdateNotificationPolicy.shouldNotify(
            decision = UpdateRelaunchDecision.LaunchFromMarker,
            isMainForeground = false,
            sdkInt = 33,
            hasPostNotificationsPermission = true,
            notificationsEnabled = true,
            channelDisabled = false,
        )
        val legacyDecision = UpdateNotificationPolicy.shouldNotify(
            decision = UpdateRelaunchDecision.LaunchFromLegacyInstallSource,
            isMainForeground = false,
            sdkInt = 33,
            hasPostNotificationsPermission = true,
            notificationsEnabled = true,
            channelDisabled = false,
        )

        assertTrue(markerDecision)
        assertTrue(legacyDecision)
    }

    @Test
    fun doesNotNotifyWithoutEligibleSelfUpdate() {
        val decision = UpdateNotificationPolicy.shouldNotify(
            decision = UpdateRelaunchDecision.DoNotLaunch,
            isMainForeground = false,
            sdkInt = 33,
            hasPostNotificationsPermission = true,
            notificationsEnabled = true,
            channelDisabled = false,
        )

        assertFalse(decision)
    }

    @Test
    fun doesNotNotifyWhenMainIsAlreadyForeground() {
        val decision = UpdateNotificationPolicy.shouldNotify(
            decision = UpdateRelaunchDecision.LaunchFromMarker,
            isMainForeground = true,
            sdkInt = 33,
            hasPostNotificationsPermission = true,
            notificationsEnabled = true,
            channelDisabled = false,
        )

        assertFalse(decision)
    }

    @Test
    fun requiresPostNotificationsPermissionOnApi33AndLater() {
        val api33Denied = UpdateNotificationPolicy.shouldNotify(
            decision = UpdateRelaunchDecision.LaunchFromMarker,
            isMainForeground = false,
            sdkInt = 33,
            hasPostNotificationsPermission = false,
            notificationsEnabled = true,
            channelDisabled = false,
        )
        val api34Denied = UpdateNotificationPolicy.shouldNotify(
            decision = UpdateRelaunchDecision.LaunchFromMarker,
            isMainForeground = false,
            sdkInt = 34,
            hasPostNotificationsPermission = false,
            notificationsEnabled = true,
            channelDisabled = false,
        )
        val api33Granted = UpdateNotificationPolicy.shouldNotify(
            decision = UpdateRelaunchDecision.LaunchFromMarker,
            isMainForeground = false,
            sdkInt = 33,
            hasPostNotificationsPermission = true,
            notificationsEnabled = true,
            channelDisabled = false,
        )

        assertFalse(api33Denied)
        assertFalse(api34Denied)
        assertTrue(api33Granted)
    }

    @Test
    fun doesNotRequirePostNotificationsPermissionBeforeApi33() {
        val decision = UpdateNotificationPolicy.shouldNotify(
            decision = UpdateRelaunchDecision.LaunchFromMarker,
            isMainForeground = false,
            sdkInt = 32,
            hasPostNotificationsPermission = false,
            notificationsEnabled = true,
            channelDisabled = false,
        )

        assertTrue(decision)
    }

    @Test
    fun doesNotNotifyWhenNotificationsAreDisabledGlobally() {
        val decision = UpdateNotificationPolicy.shouldNotify(
            decision = UpdateRelaunchDecision.LaunchFromMarker,
            isMainForeground = false,
            sdkInt = 33,
            hasPostNotificationsPermission = true,
            notificationsEnabled = false,
            channelDisabled = false,
        )

        assertFalse(decision)
    }

    @Test
    fun doesNotNotifyWhenChannelIsDisabled() {
        val decision = UpdateNotificationPolicy.shouldNotify(
            decision = UpdateRelaunchDecision.LaunchFromMarker,
            isMainForeground = false,
            sdkInt = 33,
            hasPostNotificationsPermission = true,
            notificationsEnabled = true,
            channelDisabled = true,
        )

        assertFalse(decision)
    }

    @Test
    fun usesRequiredChannelId() {
        assertEquals("ota_updates", UpdateNotificationPolicy.CHANNEL_ID)
    }
}
