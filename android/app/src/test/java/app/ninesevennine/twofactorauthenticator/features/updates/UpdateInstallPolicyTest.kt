package app.ninesevennine.twofactorauthenticator.features.updates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateInstallPolicyTest {
    private val installedVersionName = "1.2.4"
    private val nowMillis = 1_700_000_000_000L

    @Test
    fun trustedReplacementWithResultOkMeansInstalledAndKeepsRelaunchMarker() {
        val outcome = UpdateInstallPolicy.outcomeForResult(
            UpdateInstallPolicy.RESULT_OK_CODE,
            installedVersionMatchesTarget = true,
        )

        assertEquals(UpdateInstallOutcome.Installed, outcome)
        assertTrue(UpdateInstallPolicy.shouldKeepRelaunchMarker(outcome))
    }

    @Test
    fun resultOkWithoutVersionReplacementDoesNotClaimSuccess() {
        val outcome = UpdateInstallPolicy.outcomeForResult(
            UpdateInstallPolicy.RESULT_OK_CODE,
            installedVersionMatchesTarget = false,
        )

        assertEquals(UpdateInstallOutcome.Failed, outcome)
        assertFalse(UpdateInstallPolicy.shouldKeepRelaunchMarker(outcome))
    }

    @Test
    fun resultCanceledNeverClaimsSuccessOrKeepsRelaunchMarker() {
        val outcome = UpdateInstallPolicy.outcomeForResult(
            UpdateInstallPolicy.RESULT_CANCELED_CODE,
            installedVersionMatchesTarget = false,
        )

        assertEquals(UpdateInstallOutcome.Cancelled, outcome)
        assertFalse(UpdateInstallPolicy.shouldKeepRelaunchMarker(outcome))
    }

    @Test
    fun trustedReplacementWinsEvenIfResultWasCanceled() {
        val outcome = UpdateInstallPolicy.outcomeForResult(
            UpdateInstallPolicy.RESULT_CANCELED_CODE,
            installedVersionMatchesTarget = true,
        )

        assertEquals(UpdateInstallOutcome.Installed, outcome)
        assertTrue(UpdateInstallPolicy.shouldKeepRelaunchMarker(outcome))
    }

    @Test
    fun unexpectedResultCodeIsFailureAndClearsRelaunchMarker() {
        val outcome = UpdateInstallPolicy.outcomeForResult(42, installedVersionMatchesTarget = false)

        assertEquals(UpdateInstallOutcome.Failed, outcome)
        assertFalse(UpdateInstallPolicy.shouldKeepRelaunchMarker(outcome))
    }

    @Test
    fun trustedReplacementRequiresPendingInstalledAndRunningVersionsToMatch() {
        assertTrue(
            UpdateInstallPolicy.isTrustedReplacement(
                pendingVersionName = "1.2.5",
                installedVersionName = "1.2.5",
                runningVersionName = "1.2.5",
            )
        )
        assertFalse(
            UpdateInstallPolicy.isTrustedReplacement(
                pendingVersionName = "1.2.5",
                installedVersionName = "1.2.4",
                runningVersionName = "1.2.5",
            )
        )
        assertFalse(
            UpdateInstallPolicy.isTrustedReplacement(
                pendingVersionName = "1.2.5",
                installedVersionName = "1.2.5",
                runningVersionName = "1.2.4",
            )
        )
        assertFalse(
            UpdateInstallPolicy.isTrustedReplacement(
                pendingVersionName = null,
                installedVersionName = "1.2.5",
                runningVersionName = "1.2.5",
            )
        )
        assertFalse(
            UpdateInstallPolicy.isTrustedReplacement(
                pendingVersionName = "1.2.5",
                installedVersionName = null,
                runningVersionName = "1.2.5",
            )
        )
        assertFalse(
            UpdateInstallPolicy.isTrustedReplacement(
                pendingVersionName = "bad-version",
                installedVersionName = "bad-version",
                runningVersionName = "bad-version",
            )
        )
    }

    @Test
    fun reconciliationKeepsPendingInstallWhenTaskStillExistsAcrossPauseOrProcessDeath() {
        val decision = UpdateInstallPolicy.reconcilePendingTask(
            persistedTaskId = 42,
            activeTaskIds = setOf(7, 42),
        )

        assertEquals(PendingInstallReconciliation.Keep, decision)
    }

    @Test
    fun reconciliationClearsPendingInstallWhenTaskWasRemoved() {
        val decision = UpdateInstallPolicy.reconcilePendingTask(
            persistedTaskId = 42,
            activeTaskIds = setOf(7),
        )

        assertEquals(PendingInstallReconciliation.Clear, decision)
    }

    @Test
    fun reconciliationClearsWhenNoAppTasksRemain() {
        val decision = UpdateInstallPolicy.reconcilePendingTask(
            persistedTaskId = 42,
            activeTaskIds = emptySet(),
        )

        assertEquals(PendingInstallReconciliation.Clear, decision)
    }

    @Test
    fun reconciliationDoesNotCancelWhenPersistedTaskIdIsUnknown() {
        val decision = UpdateInstallPolicy.reconcilePendingTask(
            persistedTaskId = null,
            activeTaskIds = setOf(7, 42),
        )

        assertEquals(PendingInstallReconciliation.Unknown, decision)
    }

    @Test
    fun reconciliationDoesNotCancelWhenTaskQueryFails() {
        val decision = UpdateInstallPolicy.reconcilePendingTask(
            persistedTaskId = 42,
            activeTaskIds = null,
        )

        assertEquals(PendingInstallReconciliation.Unknown, decision)
    }

    @Test
    fun confirmedLivePendingInstallDoesNotExpirePastTimeout() {
        val expired = UpdateInstallPolicy.shouldExpirePendingInstall(
            reconciliation = PendingInstallReconciliation.Keep,
            startedAtMillis = nowMillis - UpdateInstallPolicy.PENDING_TIMEOUT_MS - 1L,
            nowMillis = nowMillis,
        )

        assertFalse(expired)
    }

    @Test
    fun removedPendingInstallExpiresEvenBeforeTimeout() {
        val expired = UpdateInstallPolicy.shouldExpirePendingInstall(
            reconciliation = PendingInstallReconciliation.Clear,
            startedAtMillis = nowMillis,
            nowMillis = nowMillis,
        )

        assertTrue(expired)
    }

    @Test
    fun unknownPendingInstallHasBoundedRecoveryTimeout() {
        val withinTimeout = UpdateInstallPolicy.shouldExpirePendingInstall(
            reconciliation = PendingInstallReconciliation.Unknown,
            startedAtMillis = nowMillis - UpdateInstallPolicy.PENDING_TIMEOUT_MS,
            nowMillis = nowMillis,
        )
        val pastTimeout = UpdateInstallPolicy.shouldExpirePendingInstall(
            reconciliation = PendingInstallReconciliation.Unknown,
            startedAtMillis = nowMillis - UpdateInstallPolicy.PENDING_TIMEOUT_MS - 1L,
            nowMillis = nowMillis,
        )

        assertFalse(withinTimeout)
        assertTrue(pastTimeout)
    }

    @Test
    fun requestOwnerMustMatchPersistedRequestId() {
        assertTrue(UpdateInstallPolicy.isRequestOwner("request-a", "request-a"))
        assertFalse(UpdateInstallPolicy.isRequestOwner("request-a", "request-b"))
        assertFalse(UpdateInstallPolicy.isRequestOwner(null, "request-a"))
        assertFalse(UpdateInstallPolicy.isRequestOwner("request-a", null))
    }

    @Test
    fun cleanupOnFinishRequiresFinishingOwnedUnhandledRequest() {
        assertTrue(
            UpdateInstallPolicy.shouldCleanupOnFinish(
                isFinishing = true,
                resultHandled = false,
                requestOwned = true,
            )
        )
        assertFalse(
            UpdateInstallPolicy.shouldCleanupOnFinish(
                isFinishing = false,
                resultHandled = false,
                requestOwned = true,
            )
        )
        assertFalse(
            UpdateInstallPolicy.shouldCleanupOnFinish(
                isFinishing = true,
                resultHandled = false,
                requestOwned = false,
            )
        )
        assertFalse(
            UpdateInstallPolicy.shouldCleanupOnFinish(
                isFinishing = true,
                resultHandled = true,
                requestOwned = true,
            )
        )
    }

    @Test
    fun installerLaunchRequiresResumedOwnedUnhandledActivity() {
        assertTrue(
            UpdateInstallPolicy.canLaunchInstaller(
                isResumed = true,
                isFinishing = false,
                resultHandled = false,
                requestOwned = true,
            )
        )
        assertFalse(
            UpdateInstallPolicy.canLaunchInstaller(
                isResumed = false,
                isFinishing = false,
                resultHandled = false,
                requestOwned = true,
            )
        )
        assertFalse(
            UpdateInstallPolicy.canLaunchInstaller(
                isResumed = true,
                isFinishing = true,
                resultHandled = false,
                requestOwned = true,
            )
        )
        assertFalse(
            UpdateInstallPolicy.canLaunchInstaller(
                isResumed = true,
                isFinishing = false,
                resultHandled = true,
                requestOwned = true,
            )
        )
        assertFalse(
            UpdateInstallPolicy.canLaunchInstaller(
                isResumed = true,
                isFinishing = false,
                resultHandled = false,
                requestOwned = false,
            )
        )
    }

    @Test
    fun returningToMainRequiresResumedOwnedActivity() {
        assertTrue(
            UpdateInstallPolicy.canReturnToMain(
                isResumed = true,
                isFinishing = false,
                requestOwned = true,
            )
        )
        assertFalse(
            UpdateInstallPolicy.canReturnToMain(
                isResumed = false,
                isFinishing = false,
                requestOwned = true,
            )
        )
        assertFalse(
            UpdateInstallPolicy.canReturnToMain(
                isResumed = true,
                isFinishing = true,
                requestOwned = true,
            )
        )
        assertFalse(
            UpdateInstallPolicy.canReturnToMain(
                isResumed = true,
                isFinishing = false,
                requestOwned = false,
            )
        )
    }

    @Test
    fun onlyNewerVersionCanBeRestoredAfterCancellation() {
        assertTrue(UpdateInstallPolicy.canRestoreReadyVersion("1.2.5", "1.2.4"))
        assertFalse(UpdateInstallPolicy.canRestoreReadyVersion("1.2.4", "1.2.4"))
        assertFalse(UpdateInstallPolicy.canRestoreReadyVersion("1.2.3", "1.2.4"))
        assertFalse(UpdateInstallPolicy.canRestoreReadyVersion("not-a-version", "1.2.4"))
        assertFalse(UpdateInstallPolicy.canRestoreReadyVersion("1.2.5", null))
    }

    @Test
    fun freshPendingInstallIsPrepared() {
        val decision = UpdateInstallPolicy.decideOnCreate(
            savedInstallerLaunched = false,
            pending = pending(versionName = "1.2.5", requestedAtMillis = nowMillis - 1_000L),
            installedVersionName = installedVersionName,
            nowMillis = nowMillis,
        )

        assertEquals(UpdateInstallActivityDecision.Prepare("1.2.5"), decision)
    }

    @Test
    fun freshPendingInstallAtTimeoutBoundaryIsPrepared() {
        val decision = UpdateInstallPolicy.decideOnCreate(
            savedInstallerLaunched = false,
            pending = pending(
                versionName = "1.2.5",
                requestedAtMillis = nowMillis - UpdateInstallPolicy.PENDING_TIMEOUT_MS,
            ),
            installedVersionName = installedVersionName,
            nowMillis = nowMillis,
        )

        assertEquals(UpdateInstallActivityDecision.Prepare("1.2.5"), decision)
    }

    @Test
    fun expiredPendingInstallIsRejected() {
        val decision = UpdateInstallPolicy.decideOnCreate(
            savedInstallerLaunched = false,
            pending = pending(
                versionName = "1.2.5",
                requestedAtMillis = nowMillis - UpdateInstallPolicy.PENDING_TIMEOUT_MS - 1L,
            ),
            installedVersionName = installedVersionName,
            nowMillis = nowMillis,
        )

        assertTrue(decision is UpdateInstallActivityDecision.Reject)
        assertFalse(
            UpdateInstallPolicy.isPendingFresh(
                nowMillis - UpdateInstallPolicy.PENDING_TIMEOUT_MS - 1L,
                nowMillis,
            )
        )
    }

    @Test
    fun futurePendingTimestampIsRejected() {
        val decision = UpdateInstallPolicy.decideOnCreate(
            savedInstallerLaunched = false,
            pending = pending(versionName = "1.2.5", requestedAtMillis = nowMillis + 1L),
            installedVersionName = installedVersionName,
            nowMillis = nowMillis,
        )

        assertTrue(decision is UpdateInstallActivityDecision.Reject)
        assertFalse(UpdateInstallPolicy.isPendingFresh(nowMillis + 1L, nowMillis))
    }

    @Test
    fun missingPendingInstallIsRejected() {
        val decision = UpdateInstallPolicy.decideOnCreate(
            savedInstallerLaunched = false,
            pending = null,
            installedVersionName = installedVersionName,
            nowMillis = nowMillis,
        )

        assertTrue(decision is UpdateInstallActivityDecision.Reject)
    }

    @Test
    fun pendingInstallWithInvalidVersionIsRejected() {
        val decision = UpdateInstallPolicy.decideOnCreate(
            savedInstallerLaunched = false,
            pending = pending(versionName = "not-a-version", requestedAtMillis = nowMillis),
            installedVersionName = installedVersionName,
            nowMillis = nowMillis,
        )

        assertTrue(decision is UpdateInstallActivityDecision.Reject)
    }

    @Test
    fun pendingInstallNotNewerThanInstalledVersionIsRejected() {
        val sameVersionDecision = UpdateInstallPolicy.decideOnCreate(
            savedInstallerLaunched = false,
            pending = pending(versionName = installedVersionName, requestedAtMillis = nowMillis),
            installedVersionName = installedVersionName,
            nowMillis = nowMillis,
        )
        val olderVersionDecision = UpdateInstallPolicy.decideOnCreate(
            savedInstallerLaunched = false,
            pending = pending(versionName = "1.2.3", requestedAtMillis = nowMillis),
            installedVersionName = installedVersionName,
            nowMillis = nowMillis,
        )

        assertTrue(sameVersionDecision is UpdateInstallActivityDecision.Reject)
        assertTrue(olderVersionDecision is UpdateInstallActivityDecision.Reject)
    }

    @Test
    fun savedLauncherStateWaitsForResultInsteadOfRelaunchingAcrossRotation() {
        val decision = UpdateInstallPolicy.decideOnCreate(
            savedInstallerLaunched = true,
            pending = pending(versionName = "1.2.5", requestedAtMillis = nowMillis),
            installedVersionName = installedVersionName,
            nowMillis = nowMillis,
        )

        assertEquals(UpdateInstallActivityDecision.WaitForResult, decision)
    }

    @Test
    fun persistedLaunchedStateWaitsForResultAcrossProcessDeath() {
        val decision = UpdateInstallPolicy.decideOnCreate(
            savedInstallerLaunched = false,
            pending = pending(
                versionName = "1.2.5",
                requestedAtMillis = nowMillis,
                installerLaunched = true,
            ),
            installedVersionName = installedVersionName,
            nowMillis = nowMillis,
        )

        assertEquals(UpdateInstallActivityDecision.WaitForResult, decision)
    }

    @Test
    fun persistedLaunchedStateWaitsEvenWhenPendingTimestampIsStale() {
        val decision = UpdateInstallPolicy.decideOnCreate(
            savedInstallerLaunched = true,
            pending = pending(
                versionName = "1.2.5",
                requestedAtMillis = nowMillis - UpdateInstallPolicy.PENDING_TIMEOUT_MS - 1L,
                installerLaunched = true,
            ),
            installedVersionName = installedVersionName,
            nowMillis = nowMillis,
        )

        assertEquals(UpdateInstallActivityDecision.WaitForResult, decision)
    }

    @Test
    fun trustedSystemInstallerFlagsAreAccepted() {
        assertTrue(UpdateInstallPolicy.isTrustedSystemInstaller(1 shl 0))
        assertTrue(UpdateInstallPolicy.isTrustedSystemInstaller(1 shl 7))
        assertTrue(UpdateInstallPolicy.isTrustedSystemInstaller((1 shl 0) or (1 shl 7)))
    }

    @Test
    fun nonSystemInstallerFlagsAreRejected() {
        assertFalse(UpdateInstallPolicy.isTrustedSystemInstaller(0))
        assertFalse(UpdateInstallPolicy.isTrustedSystemInstaller(1 shl 5))
        assertFalse(UpdateInstallPolicy.isTrustedSystemInstaller(1 shl 8))
    }

    private fun pending(
        versionName: String,
        requestedAtMillis: Long,
        installerLaunched: Boolean = false,
        requestId: String = "request-a",
    ) = PendingUpdateInstall(
        requestId = requestId,
        versionName = versionName,
        requestedAtMillis = requestedAtMillis,
        installerLaunched = installerLaunched,
    )
}
