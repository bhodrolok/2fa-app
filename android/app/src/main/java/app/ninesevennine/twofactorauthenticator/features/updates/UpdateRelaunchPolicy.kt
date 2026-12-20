package app.ninesevennine.twofactorauthenticator.features.updates

internal sealed interface UpdateRelaunchDecision {
    data object DoNotLaunch : UpdateRelaunchDecision
    data object LaunchFromMarker : UpdateRelaunchDecision
    data object LaunchFromLegacyInstallSource : UpdateRelaunchDecision
}

internal object UpdateRelaunchPolicy {
    const val RECENT_INSTALL_WINDOW_MS = 15L * 60L * 1000L

    fun decide(
        packageName: String,
        installedVersionName: String?,
        marker: UpdateRelaunchMarker?,
        initiatingPackageName: String?,
        lastUpdateTimeMillis: Long?,
        nowMillis: Long,
        resolvedInstallerPackageName: String? = null,
    ): UpdateRelaunchDecision {
        if (marker != null) {
            val initiatorEligible = initiatingPackageName == null ||
                initiatingPackageName == packageName ||
                (resolvedInstallerPackageName != null &&
                    initiatingPackageName == resolvedInstallerPackageName)
            val markedSelfUpdate = marker.packageName == packageName &&
                marker.versionName == installedVersionName &&
                isRecent(marker.initiatedAtMillis, nowMillis) &&
                initiatorEligible
            return if (markedSelfUpdate) {
                UpdateRelaunchDecision.LaunchFromMarker
            } else {
                UpdateRelaunchDecision.DoNotLaunch
            }
        }

        val legacySelfUpdate = initiatingPackageName == packageName &&
            isRecent(lastUpdateTimeMillis, nowMillis)
        if (legacySelfUpdate) return UpdateRelaunchDecision.LaunchFromLegacyInstallSource

        return UpdateRelaunchDecision.DoNotLaunch
    }

    private fun isRecent(timestampMillis: Long?, nowMillis: Long): Boolean {
        if (timestampMillis == null || timestampMillis <= 0L) return false
        val age = nowMillis - timestampMillis
        return age in 0L..RECENT_INSTALL_WINDOW_MS
    }
}
