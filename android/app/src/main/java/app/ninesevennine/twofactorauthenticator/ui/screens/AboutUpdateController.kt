package app.ninesevennine.twofactorauthenticator.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.util.Log
import android.widget.Toast
import app.ninesevennine.twofactorauthenticator.R
import app.ninesevennine.twofactorauthenticator.features.updates.InstallLaunchResult
import app.ninesevennine.twofactorauthenticator.features.updates.UpdateManager
import app.ninesevennine.twofactorauthenticator.features.updates.UpdateState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * UI state for the Settings > About update flow.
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
 * Adapter between the About UI and the OTA [UpdateManager].
 *
 * Construction only observes the manager's state; it never starts a network
 * check. All network and installer work starts from an explicit user action.
 */
class UpdateManagerAboutController(
    private val context: Context,
    private val scope: CoroutineScope,
) : AboutUpdateController {
    private val _state = MutableStateFlow<AboutUpdateState>(mapState(UpdateManager.state.value))
    override val state: StateFlow<AboutUpdateState> = _state.asStateFlow()

    init {
        scope.launch {
            UpdateManager.state.collect { _state.value = mapState(it) }
        }
    }

    override fun checkForUpdates() {
        scope.launch {
            UpdateManager.checkForUpdates(context)
        }
    }

    override fun downloadUpdate() {
        scope.launch {
            UpdateManager.downloadAndVerify(context)
        }
    }

    override fun installUpdate() {
        when (val result = UpdateManager.requestInstall(context)) {
            InstallLaunchResult.Started -> {
                try {
                    context.startActivity(UpdateManager.installActivityIntent(context))
                } catch (e: Exception) {
                    Log.e(TAG, "startInstallActivity", e)
                    UpdateManager.abortInstallLaunch(
                        context,
                        "Update install failed: Unable to open update installer",
                    )
                }
            }
            InstallLaunchResult.NeedsInstallPermission -> {
                try {
                    context.startActivity(UpdateManager.installPermissionSettingsIntent(context))
                    Toast.makeText(
                        context,
                        R.string.screen_settings_about_install_permission_required,
                        Toast.LENGTH_LONG,
                    ).show()
                } catch (e: ActivityNotFoundException) {
                    Log.e(TAG, "installPermissionSettingsIntent", e)
                    Toast.makeText(
                        context,
                        R.string.screen_settings_about_install_permission_unavailable,
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
            is InstallLaunchResult.Failed -> Unit // UpdateManager publishes the Error state.
        }
    }

    private fun mapState(state: UpdateState): AboutUpdateState = when (state) {
        UpdateState.Idle -> AboutUpdateState.Idle
        UpdateState.Checking -> AboutUpdateState.Checking
        UpdateState.UpToDate -> AboutUpdateState.UpToDate
        is UpdateState.Available -> AboutUpdateState.UpdateAvailable(
            versionName = state.versionName,
            changelogSnippet = state.changelogSnippet,
        )
        is UpdateState.Downloading -> AboutUpdateState.Downloading(
            progress = (state.progress.coerceIn(0, 100) / 100f),
        )
        is UpdateState.ReadyToInstall -> AboutUpdateState.ReadyToInstall(
            versionName = state.versionName,
        )
        is UpdateState.Error -> AboutUpdateState.Error(state.message)
    }

    private companion object {
        const val TAG = "AboutUpdateController"
    }
}
