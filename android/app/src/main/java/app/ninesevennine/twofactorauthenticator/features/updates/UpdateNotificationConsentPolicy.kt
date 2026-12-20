package app.ninesevennine.twofactorauthenticator.features.updates

internal enum class UpdateNotificationConsentDecision {
    ProceedWithInstall,
    ShowExplanation,
}

internal object UpdateNotificationConsentPolicy {
    const val POST_NOTIFICATIONS_API = 33

    fun decide(
        isStandardFlavor: Boolean,
        sdkInt: Int,
        installPermissionGranted: Boolean,
        notificationPermissionDeclared: Boolean,
        notificationPermissionGranted: Boolean,
        consentAlreadyOffered: Boolean,
    ): UpdateNotificationConsentDecision {
        if (!isStandardFlavor) return UpdateNotificationConsentDecision.ProceedWithInstall
        if (sdkInt < POST_NOTIFICATIONS_API) return UpdateNotificationConsentDecision.ProceedWithInstall
        if (!installPermissionGranted) return UpdateNotificationConsentDecision.ProceedWithInstall
        if (!notificationPermissionDeclared) return UpdateNotificationConsentDecision.ProceedWithInstall
        if (notificationPermissionGranted) return UpdateNotificationConsentDecision.ProceedWithInstall
        if (consentAlreadyOffered) return UpdateNotificationConsentDecision.ProceedWithInstall
        return UpdateNotificationConsentDecision.ShowExplanation
    }
}
