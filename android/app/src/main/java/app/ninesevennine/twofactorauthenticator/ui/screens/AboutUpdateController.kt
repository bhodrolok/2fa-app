package app.ninesevennine.twofactorauthenticator.ui.screens

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * UI state for the Settings > About update flow.
 *
 * This mirrors the `features.updates.UpdateState` contract from issue #5 so the
 * About section can stay independent of the OTA module until it is merged.
 */
sealed interface AboutUpdateState {
    data object Idle : AboutUpdateState
    data object Checking : AboutUpdateState
    data object UpToDate : AboutUpdateState

    data class UpdateAvailable(
        val versionName: String,
        val changelogSnippet: String,
    ) : AboutUpdateState

    /** [progress] is a fraction in `0f..1f`. */
    data class Downloading(val progress: Float) : AboutUpdateState

    data class ReadyToInstall(val versionName: String) : AboutUpdateState

    data class Error(val message: String) : AboutUpdateState
}

/**
 * Boundary between Settings > About and the update implementation.
 *
 * The UI only renders [state] and forwards explicit user actions. Constructing
 * a controller must not perform a network check: update checks are manual-only
 * and start from [checkForUpdates].
 */
interface AboutUpdateController {
    val state: StateFlow<AboutUpdateState>

    /** Called by the manual "Check for updates" action and retry action. */
    fun checkForUpdates()

    /** Starts downloading and verifying the available update. */
    fun downloadUpdate()

    /** Installs the downloaded and verified update. */
    fun installUpdate()
}

/**
 * Placeholder controller until `features.updates` from issue #5 is available.
 *
 * INTEGRATION POINT (when the OTA module lands):
 * Replace the `PlaceholderAboutUpdateController` construction in `Settings.kt`
 * with an adapter around `features.updates.UpdateManager`. The adapter should:
 *
 * - map `UpdateManager`'s `StateFlow<UpdateState>` to [AboutUpdateState]:
 *   - `UpdateState.Idle` -> [AboutUpdateState.Idle]
 *   - `UpdateState.Checking` -> [AboutUpdateState.Checking]
 *   - `UpdateState.UpToDate` -> [AboutUpdateState.UpToDate]
 *   - `UpdateState.Available(versionName, changelogSnippet, _, _)` ->
 *     [AboutUpdateState.UpdateAvailable]
 *   - `UpdateState.Downloading(progress)` -> [AboutUpdateState.Downloading]
 *   - `UpdateState.ReadyToInstall(_, versionName)` ->
 *     [AboutUpdateState.ReadyToInstall]
 *   - `UpdateState.Error(message)` -> [AboutUpdateState.Error]
 * - forward [checkForUpdates] to `UpdateManager.checkForUpdates()`
 * - forward [downloadUpdate] to the manager's download/verify entry point
 * - forward [installUpdate] to the manager's install entry point
 *
 * The adapter must start in [AboutUpdateState.Idle] and must not trigger a
 * check when constructed, because opening Settings must not use the network.
 */
class PlaceholderAboutUpdateController(
    private val scope: CoroutineScope,
    private val unavailableMessage: String,
) : AboutUpdateController {
    private val _state = MutableStateFlow<AboutUpdateState>(AboutUpdateState.Idle)
    override val state: StateFlow<AboutUpdateState> = _state.asStateFlow()

    private var checkJob: Job? = null

    override fun checkForUpdates() {
        if (checkJob?.isActive == true) return

        _state.value = AboutUpdateState.Checking
        checkJob = scope.launch {
            // The OTA module is not wired into this build yet; surface an error
            // instead of pretending a network check succeeded.
            delay(PLACEHOLDER_CHECK_DELAY_MS)
            _state.value = AboutUpdateState.Error(unavailableMessage)
        }
    }

    override fun downloadUpdate() {
        _state.value = AboutUpdateState.Error(unavailableMessage)
    }

    override fun installUpdate() {
        _state.value = AboutUpdateState.Error(unavailableMessage)
    }

    private companion object {
        const val PLACEHOLDER_CHECK_DELAY_MS = 300L
    }
}
