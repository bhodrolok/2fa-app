package app.ninesevennine.twofactorauthenticator.features.updates

import org.junit.Assert.assertEquals
import org.junit.Test

class UpdateRelaunchPolicyTest {
    private val packageName = "io.github.bhodrolok.twofactorauthenticator"
    private val installedVersionName = "1.2.4"
    private val nowMillis = 1_700_000_000_000L

    @Test
    fun launchesFromRecentMatchingMarker() {
        val decision = UpdateRelaunchPolicy.decide(
            packageName = packageName,
            installedVersionName = installedVersionName,
            marker = UpdateRelaunchMarker(
                packageName = packageName,
                versionName = installedVersionName,
                initiatedAtMillis = nowMillis - 1_000L,
            ),
            initiatingPackageName = packageName,
            lastUpdateTimeMillis = nowMillis,
            nowMillis = nowMillis,
        )

        assertEquals(UpdateRelaunchDecision.LaunchFromMarker, decision)
    }

    @Test
    fun launchesFromMarkerWhenInitiatingPackageIsUnavailable() {
        val decision = UpdateRelaunchPolicy.decide(
            packageName = packageName,
            installedVersionName = installedVersionName,
            marker = UpdateRelaunchMarker(
                packageName = packageName,
                versionName = installedVersionName,
                initiatedAtMillis = nowMillis,
            ),
            initiatingPackageName = null,
            lastUpdateTimeMillis = null,
            nowMillis = nowMillis,
        )

        assertEquals(UpdateRelaunchDecision.LaunchFromMarker, decision)
    }

    @Test
    fun rejectsMarkerWhenAnotherPackageInitiatedInstall() {
        val decision = UpdateRelaunchPolicy.decide(
            packageName = packageName,
            installedVersionName = installedVersionName,
            marker = UpdateRelaunchMarker(
                packageName = packageName,
                versionName = installedVersionName,
                initiatedAtMillis = nowMillis,
            ),
            initiatingPackageName = "com.android.vending",
            lastUpdateTimeMillis = nowMillis,
            nowMillis = nowMillis,
        )

        assertEquals(UpdateRelaunchDecision.DoNotLaunch, decision)
    }

    @Test
    fun launchesFromMarkerWhenResolvedSystemInstallerActsAsInitiator() {
        val decision = UpdateRelaunchPolicy.decide(
            packageName = packageName,
            installedVersionName = installedVersionName,
            marker = UpdateRelaunchMarker(
                packageName = packageName,
                versionName = installedVersionName,
                initiatedAtMillis = nowMillis - 1_000L,
            ),
            initiatingPackageName = "com.google.android.packageinstaller",
            lastUpdateTimeMillis = nowMillis,
            nowMillis = nowMillis,
            resolvedInstallerPackageName = "com.google.android.packageinstaller",
        )

        assertEquals(UpdateRelaunchDecision.LaunchFromMarker, decision)
    }

    @Test
    fun rejectsStaleMarkerEvenWhenResolvedSystemInstallerActsAsInitiator() {
        val decision = UpdateRelaunchPolicy.decide(
            packageName = packageName,
            installedVersionName = installedVersionName,
            marker = UpdateRelaunchMarker(
                packageName = packageName,
                versionName = installedVersionName,
                initiatedAtMillis = nowMillis - UpdateRelaunchPolicy.RECENT_INSTALL_WINDOW_MS - 1L,
            ),
            initiatingPackageName = "com.google.android.packageinstaller",
            lastUpdateTimeMillis = nowMillis,
            nowMillis = nowMillis,
            resolvedInstallerPackageName = "com.google.android.packageinstaller",
        )

        assertEquals(UpdateRelaunchDecision.DoNotLaunch, decision)
    }

    @Test
    fun rejectsMarkerWhenDifferentSystemPackageActsAsInitiator() {
        val decision = UpdateRelaunchPolicy.decide(
            packageName = packageName,
            installedVersionName = installedVersionName,
            marker = UpdateRelaunchMarker(
                packageName = packageName,
                versionName = installedVersionName,
                initiatedAtMillis = nowMillis - 1_000L,
            ),
            initiatingPackageName = "com.android.vending",
            lastUpdateTimeMillis = nowMillis,
            nowMillis = nowMillis,
            resolvedInstallerPackageName = "com.google.android.packageinstaller",
        )

        assertEquals(UpdateRelaunchDecision.DoNotLaunch, decision)
    }

    @Test
    fun rejectsResolvedSystemInstallerLegacyUpdateWithoutMarker() {
        val decision = UpdateRelaunchPolicy.decide(
            packageName = packageName,
            installedVersionName = installedVersionName,
            marker = null,
            initiatingPackageName = "com.google.android.packageinstaller",
            lastUpdateTimeMillis = nowMillis,
            nowMillis = nowMillis,
            resolvedInstallerPackageName = "com.google.android.packageinstaller",
        )

        assertEquals(UpdateRelaunchDecision.DoNotLaunch, decision)
    }

    @Test
    fun rejectsStaleMarkerWithoutLegacySelfUpdateEvidence() {
        val decision = UpdateRelaunchPolicy.decide(
            packageName = packageName,
            installedVersionName = installedVersionName,
            marker = UpdateRelaunchMarker(
                packageName = packageName,
                versionName = installedVersionName,
                initiatedAtMillis = nowMillis - UpdateRelaunchPolicy.RECENT_INSTALL_WINDOW_MS - 1L,
            ),
            initiatingPackageName = "com.android.documentsui",
            lastUpdateTimeMillis = nowMillis,
            nowMillis = nowMillis,
        )

        assertEquals(UpdateRelaunchDecision.DoNotLaunch, decision)
    }

    @Test
    fun rejectsMarkerWhenInstalledVersionDiffers() {
        val decision = UpdateRelaunchPolicy.decide(
            packageName = packageName,
            installedVersionName = installedVersionName,
            marker = UpdateRelaunchMarker(
                packageName = packageName,
                versionName = "1.2.5",
                initiatedAtMillis = nowMillis,
            ),
            initiatingPackageName = "com.android.documentsui",
            lastUpdateTimeMillis = nowMillis,
            nowMillis = nowMillis,
        )

        assertEquals(UpdateRelaunchDecision.DoNotLaunch, decision)
    }

    @Test
    fun rejectsStaleMarkerEvenWithSelfInstallSource() {
        val decision = UpdateRelaunchPolicy.decide(
            packageName = packageName,
            installedVersionName = installedVersionName,
            marker = UpdateRelaunchMarker(
                packageName = packageName,
                versionName = installedVersionName,
                initiatedAtMillis = nowMillis - UpdateRelaunchPolicy.RECENT_INSTALL_WINDOW_MS - 1L,
            ),
            initiatingPackageName = packageName,
            lastUpdateTimeMillis = nowMillis,
            nowMillis = nowMillis,
        )

        assertEquals(UpdateRelaunchDecision.DoNotLaunch, decision)
    }

    @Test
    fun rejectsMismatchedMarkerEvenWithSelfInstallSource() {
        val decision = UpdateRelaunchPolicy.decide(
            packageName = packageName,
            installedVersionName = installedVersionName,
            marker = UpdateRelaunchMarker(
                packageName = packageName,
                versionName = "1.2.5",
                initiatedAtMillis = nowMillis,
            ),
            initiatingPackageName = packageName,
            lastUpdateTimeMillis = nowMillis,
            nowMillis = nowMillis,
        )

        assertEquals(UpdateRelaunchDecision.DoNotLaunch, decision)
    }

    @Test
    fun launchesForLegacyUnmarkedSelfUpdate() {
        val decision = UpdateRelaunchPolicy.decide(
            packageName = packageName,
            installedVersionName = installedVersionName,
            marker = null,
            initiatingPackageName = packageName,
            lastUpdateTimeMillis = nowMillis - 1_000L,
            nowMillis = nowMillis,
        )

        assertEquals(UpdateRelaunchDecision.LaunchFromLegacyInstallSource, decision)
    }

    @Test
    fun rejectsLegacyUpdateInitiatedByAnotherPackage() {
        val decision = UpdateRelaunchPolicy.decide(
            packageName = packageName,
            installedVersionName = installedVersionName,
            marker = null,
            initiatingPackageName = "com.android.vending",
            lastUpdateTimeMillis = nowMillis,
            nowMillis = nowMillis,
        )

        assertEquals(UpdateRelaunchDecision.DoNotLaunch, decision)
    }

    @Test
    fun rejectsLegacyUpdateWithoutInitiatingPackage() {
        val decision = UpdateRelaunchPolicy.decide(
            packageName = packageName,
            installedVersionName = installedVersionName,
            marker = null,
            initiatingPackageName = null,
            lastUpdateTimeMillis = nowMillis,
            nowMillis = nowMillis,
        )

        assertEquals(UpdateRelaunchDecision.DoNotLaunch, decision)
    }

    @Test
    fun rejectsLegacyUpdateWhenInstallTimeIsStale() {
        val decision = UpdateRelaunchPolicy.decide(
            packageName = packageName,
            installedVersionName = installedVersionName,
            marker = null,
            initiatingPackageName = packageName,
            lastUpdateTimeMillis = nowMillis - UpdateRelaunchPolicy.RECENT_INSTALL_WINDOW_MS - 1L,
            nowMillis = nowMillis,
        )

        assertEquals(UpdateRelaunchDecision.DoNotLaunch, decision)
    }

    @Test
    fun rejectsMissingInstallTime() {
        val decision = UpdateRelaunchPolicy.decide(
            packageName = packageName,
            installedVersionName = installedVersionName,
            marker = null,
            initiatingPackageName = packageName,
            lastUpdateTimeMillis = null,
            nowMillis = nowMillis,
        )

        assertEquals(UpdateRelaunchDecision.DoNotLaunch, decision)
    }

    @Test
    fun rejectsFutureTimestamp() {
        val markerDecision = UpdateRelaunchPolicy.decide(
            packageName = packageName,
            installedVersionName = installedVersionName,
            marker = UpdateRelaunchMarker(
                packageName = packageName,
                versionName = installedVersionName,
                initiatedAtMillis = nowMillis + 1L,
            ),
            initiatingPackageName = packageName,
            lastUpdateTimeMillis = null,
            nowMillis = nowMillis,
        )
        val legacyDecision = UpdateRelaunchPolicy.decide(
            packageName = packageName,
            installedVersionName = installedVersionName,
            marker = null,
            initiatingPackageName = packageName,
            lastUpdateTimeMillis = nowMillis + 1L,
            nowMillis = nowMillis,
        )

        assertEquals(UpdateRelaunchDecision.DoNotLaunch, markerDecision)
        assertEquals(UpdateRelaunchDecision.DoNotLaunch, legacyDecision)
    }

    @Test
    fun acceptsAgeAtRecentWindowBoundary() {
        val markerBoundary = UpdateRelaunchPolicy.decide(
            packageName = packageName,
            installedVersionName = installedVersionName,
            marker = UpdateRelaunchMarker(
                packageName = packageName,
                versionName = installedVersionName,
                initiatedAtMillis = nowMillis - UpdateRelaunchPolicy.RECENT_INSTALL_WINDOW_MS,
            ),
            initiatingPackageName = null,
            lastUpdateTimeMillis = null,
            nowMillis = nowMillis,
        )
        val legacyBoundary = UpdateRelaunchPolicy.decide(
            packageName = packageName,
            installedVersionName = installedVersionName,
            marker = null,
            initiatingPackageName = packageName,
            lastUpdateTimeMillis = nowMillis - UpdateRelaunchPolicy.RECENT_INSTALL_WINDOW_MS,
            nowMillis = nowMillis,
        )

        assertEquals(UpdateRelaunchDecision.LaunchFromMarker, markerBoundary)
        assertEquals(UpdateRelaunchDecision.LaunchFromLegacyInstallSource, legacyBoundary)
    }

    @Test
    fun doesNotAssumeOtaOriginWhenMarkerAndSelfInstallSourceAreAbsent() {
        val decision = UpdateRelaunchPolicy.decide(
            packageName = packageName,
            installedVersionName = "1.2.4",
            marker = null,
            initiatingPackageName = "com.google.android.packageinstaller",
            lastUpdateTimeMillis = nowMillis,
            nowMillis = nowMillis,
        )

        assertEquals(UpdateRelaunchDecision.DoNotLaunch, decision)
    }
}
