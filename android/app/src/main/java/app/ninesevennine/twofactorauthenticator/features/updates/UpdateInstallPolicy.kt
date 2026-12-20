package app.ninesevennine.twofactorauthenticator.features.updates

internal enum class PendingInstallReconciliation {
    Keep,
    Clear,
    Unknown,
}

internal enum class UpdateInstallOutcome {
    Installed,
    Cancelled,
    Failed,
}

internal sealed interface UpdateInstallActivityDecision {
    data class Prepare(val versionName: String) : UpdateInstallActivityDecision
    data object WaitForResult : UpdateInstallActivityDecision
    data class Reject(val reason: String) : UpdateInstallActivityDecision
}

internal object UpdateInstallPolicy {
    const val RESULT_OK_CODE = -1
    const val RESULT_CANCELED_CODE = 0
    const val PENDING_TIMEOUT_MS = 15L * 60L * 1000L

    // Values from android.content.pm.ApplicationInfo, kept local so the policy stays unit-testable.
    private const val FLAG_SYSTEM = 1 shl 0
    private const val FLAG_UPDATED_SYSTEM_APP = 1 shl 7

    fun outcomeForResult(
        resultCode: Int,
        installedVersionMatchesTarget: Boolean,
    ): UpdateInstallOutcome = when {
        installedVersionMatchesTarget -> UpdateInstallOutcome.Installed
        resultCode == RESULT_CANCELED_CODE -> UpdateInstallOutcome.Cancelled
        else -> UpdateInstallOutcome.Failed
    }

    fun shouldKeepRelaunchMarker(outcome: UpdateInstallOutcome): Boolean =
        outcome == UpdateInstallOutcome.Installed

    fun isTrustedReplacement(
        pendingVersionName: String?,
        installedVersionName: String?,
        runningVersionName: String?,
    ): Boolean {
        if (pendingVersionName == null) return false
        if (installedVersionName == null || runningVersionName == null) return false
        if (SemVer.parse(pendingVersionName) == null) return false
        return pendingVersionName == installedVersionName &&
            pendingVersionName == runningVersionName
    }

    fun reconcilePendingTask(
        persistedTaskId: Int?,
        activeTaskIds: Set<Int>?,
    ): PendingInstallReconciliation {
        if (persistedTaskId == null || activeTaskIds == null) {
            return PendingInstallReconciliation.Unknown
        }
        return if (persistedTaskId in activeTaskIds) {
            PendingInstallReconciliation.Keep
        } else {
            PendingInstallReconciliation.Clear
        }
    }

    fun shouldExpirePendingInstall(
        reconciliation: PendingInstallReconciliation,
        startedAtMillis: Long,
        nowMillis: Long,
    ): Boolean = when (reconciliation) {
        PendingInstallReconciliation.Keep -> false
        PendingInstallReconciliation.Clear -> true
        PendingInstallReconciliation.Unknown -> !isPendingFresh(startedAtMillis, nowMillis)
    }

    fun isRequestOwner(activityRequestId: String?, pendingRequestId: String?): Boolean =
        activityRequestId != null && activityRequestId == pendingRequestId

    fun shouldCleanupOnFinish(
        isFinishing: Boolean,
        resultHandled: Boolean,
        requestOwned: Boolean,
    ): Boolean = isFinishing && !resultHandled && requestOwned

    fun canLaunchInstaller(
        isResumed: Boolean,
        isFinishing: Boolean,
        resultHandled: Boolean,
        requestOwned: Boolean,
    ): Boolean = isResumed && !isFinishing && !resultHandled && requestOwned

    fun canReturnToMain(
        isResumed: Boolean,
        isFinishing: Boolean,
        requestOwned: Boolean,
    ): Boolean = isResumed && !isFinishing && requestOwned

    fun isTrustedSystemInstaller(applicationFlags: Int): Boolean =
        applicationFlags and FLAG_SYSTEM != 0 ||
            applicationFlags and FLAG_UPDATED_SYSTEM_APP != 0

    fun canRestoreReadyVersion(versionName: String, installedVersionName: String?): Boolean {
        val target = SemVer.parse(versionName) ?: return false
        val installed = installedVersionName?.let(SemVer::parse) ?: return false
        return target > installed
    }

    fun isPendingFresh(requestedAtMillis: Long, nowMillis: Long): Boolean {
        if (requestedAtMillis <= 0L) return false
        val age = nowMillis - requestedAtMillis
        return age in 0L..PENDING_TIMEOUT_MS
    }

    fun decideOnCreate(
        savedInstallerLaunched: Boolean,
        pending: PendingUpdateInstall?,
        installedVersionName: String,
        nowMillis: Long,
    ): UpdateInstallActivityDecision {
        if (savedInstallerLaunched || pending?.installerLaunched == true) {
            return UpdateInstallActivityDecision.WaitForResult
        }
        if (pending == null) {
            return UpdateInstallActivityDecision.Reject("No pending update installation")
        }
        if (!isPendingFresh(pending.requestedAtMillis, nowMillis)) {
            return UpdateInstallActivityDecision.Reject("Pending update installation expired")
        }
        val target = SemVer.parse(pending.versionName)
            ?: return UpdateInstallActivityDecision.Reject("Invalid pending update version")
        val installed = SemVer.parse(installedVersionName)
        if (installed != null && target <= installed) {
            return UpdateInstallActivityDecision.Reject("Pending update is not newer than the installed version")
        }
        return UpdateInstallActivityDecision.Prepare(target.versionName)
    }
}
