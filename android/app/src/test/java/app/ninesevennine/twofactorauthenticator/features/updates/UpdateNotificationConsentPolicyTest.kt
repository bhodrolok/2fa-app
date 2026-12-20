package app.ninesevennine.twofactorauthenticator.features.updates

import org.junit.Assert.assertEquals
import org.junit.Test

class UpdateNotificationConsentPolicyTest {
    @Test
    fun showsExplanationOnApi33StandardBuildWhenEligible() {
        val decision = UpdateNotificationConsentPolicy.decide(
            isStandardFlavor = true,
            sdkInt = 33,
            installPermissionGranted = true,
            notificationPermissionDeclared = true,
            notificationPermissionGranted = false,
            consentAlreadyOffered = false,
        )

        assertEquals(UpdateNotificationConsentDecision.ShowExplanation, decision)
    }

    @Test
    fun showsExplanationOnNewerApiLevels() {
        val decision = UpdateNotificationConsentPolicy.decide(
            isStandardFlavor = true,
            sdkInt = 36,
            installPermissionGranted = true,
            notificationPermissionDeclared = true,
            notificationPermissionGranted = false,
            consentAlreadyOffered = false,
        )

        assertEquals(UpdateNotificationConsentDecision.ShowExplanation, decision)
    }

    @Test
    fun proceedsBelowApi33() {
        val decision = UpdateNotificationConsentPolicy.decide(
            isStandardFlavor = true,
            sdkInt = 32,
            installPermissionGranted = true,
            notificationPermissionDeclared = true,
            notificationPermissionGranted = false,
            consentAlreadyOffered = false,
        )

        assertEquals(UpdateNotificationConsentDecision.ProceedWithInstall, decision)
    }

    @Test
    fun proceedsOnNonStandardFlavor() {
        val decision = UpdateNotificationConsentPolicy.decide(
            isStandardFlavor = false,
            sdkInt = 33,
            installPermissionGranted = true,
            notificationPermissionDeclared = true,
            notificationPermissionGranted = false,
            consentAlreadyOffered = false,
        )

        assertEquals(UpdateNotificationConsentDecision.ProceedWithInstall, decision)
    }

    @Test
    fun proceedsWhenInstallSourcePermissionIsMissing() {
        val decision = UpdateNotificationConsentPolicy.decide(
            isStandardFlavor = true,
            sdkInt = 33,
            installPermissionGranted = false,
            notificationPermissionDeclared = true,
            notificationPermissionGranted = false,
            consentAlreadyOffered = false,
        )

        assertEquals(UpdateNotificationConsentDecision.ProceedWithInstall, decision)
    }

    @Test
    fun proceedsWhenNotificationPermissionIsAlreadyGranted() {
        val decision = UpdateNotificationConsentPolicy.decide(
            isStandardFlavor = true,
            sdkInt = 33,
            installPermissionGranted = true,
            notificationPermissionDeclared = true,
            notificationPermissionGranted = true,
            consentAlreadyOffered = false,
        )

        assertEquals(UpdateNotificationConsentDecision.ProceedWithInstall, decision)
    }

    @Test
    fun proceedsWhenConsentWasAlreadyOffered() {
        val decision = UpdateNotificationConsentPolicy.decide(
            isStandardFlavor = true,
            sdkInt = 33,
            installPermissionGranted = true,
            notificationPermissionDeclared = true,
            notificationPermissionGranted = false,
            consentAlreadyOffered = true,
        )

        assertEquals(UpdateNotificationConsentDecision.ProceedWithInstall, decision)
    }

    @Test
    fun proceedsWhenNotificationPermissionIsUnavailable() {
        val decision = UpdateNotificationConsentPolicy.decide(
            isStandardFlavor = true,
            sdkInt = 33,
            installPermissionGranted = true,
            notificationPermissionDeclared = false,
            notificationPermissionGranted = false,
            consentAlreadyOffered = false,
        )

        assertEquals(UpdateNotificationConsentDecision.ProceedWithInstall, decision)
    }
}
