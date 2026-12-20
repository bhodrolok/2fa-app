package app.ninesevennine.twofactorauthenticator.features.updates

/**
 * UI-facing state contract for manual in-app OTA updates.
 *
 * See the shared contract on issue #5. The About UI (#6) may observe these
 * states, but must not trigger any network work when it is opened.
 */
sealed interface UpdateState {
    data object Idle : UpdateState

    data object Checking : UpdateState

    data object UpToDate : UpdateState

    data class Available(
        val versionName: String,
        val changelogSnippet: String,
        val downloadUrl: String,
        val sha256Url: String,
    ) : UpdateState

    /**
     * @param progress Download progress in percent (0..100).
     */
    data class Downloading(val progress: Int) : UpdateState

    data class ReadyToInstall(
        val apkPath: String,
        val versionName: String,
    ) : UpdateState

    data class Error(val message: String) : UpdateState
}
