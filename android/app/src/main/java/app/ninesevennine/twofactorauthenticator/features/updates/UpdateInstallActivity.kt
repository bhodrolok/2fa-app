package app.ninesevennine.twofactorauthenticator.features.updates

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.lifecycleScope
import app.ninesevennine.twofactorauthenticator.BuildConfig
import app.ninesevennine.twofactorauthenticator.R
import app.ninesevennine.twofactorauthenticator.features.Theme
import app.ninesevennine.twofactorauthenticator.features.ThemeOption
import app.ninesevennine.twofactorauthenticator.features.setScreenSecure
import app.ninesevennine.twofactorauthenticator.ui.InterVariable
import app.ninesevennine.twofactorauthenticator.utils.Config
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class UpdateInstallActivity : ComponentActivity() {
    private lateinit var installerLauncher: ActivityResultLauncher<Intent>

    private var installerLaunched = false
    private var resultHandled = false
    private var returnToMainPending = false
    private var returnToMainHandled = false
    private var pendingVersionName: String? = null
    private var pendingRequestId: String? = null
    private var grantedUriString: String? = null
    private var verificationJob: Job? = null

    private val resumeFallback = Runnable {
        if (installerLaunched && !resultHandled && !isFinishing) {
            handleInstallerResult(UpdateInstallPolicy.RESULT_CANCELED_CODE)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Config.load(this)
        setScreenSecure(this, Config.isUsingScreenSecurity)
        applyLocalWindowStyling()

        installerLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->
            handleInstallerResult(result.resultCode)
        }

        setContent {
            UpdateInstallLoading()
        }

        val savedLaunched = savedInstanceState?.getBoolean(KEY_INSTALLER_LAUNCHED, false) ?: false
        installerLaunched = savedLaunched
        resultHandled = savedInstanceState?.getBoolean(KEY_RESULT_HANDLED, false) ?: false
        returnToMainPending = savedInstanceState?.getBoolean(KEY_RETURN_TO_MAIN, false) ?: false
        pendingVersionName = savedInstanceState?.getString(KEY_VERSION_NAME)
        pendingRequestId = savedInstanceState?.getString(KEY_REQUEST_ID)
        grantedUriString = savedInstanceState?.getString(KEY_URI)

        // Launch intent extras are untrusted; the pending request lives only in app-private storage.
        val pending = UpdateInstallStore.read(this)
        if (pendingRequestId == null) pendingRequestId = pending?.requestId
        if (pendingVersionName == null) pendingVersionName = pending?.versionName

        if (resultHandled && !returnToMainPending) {
            finish()
            return
        }

        val decision = UpdateInstallPolicy.decideOnCreate(
            savedInstallerLaunched = savedLaunched,
            pending = pending,
            installedVersionName = BuildConfig.VERSION_NAME,
            nowMillis = System.currentTimeMillis(),
        )
        when (decision) {
            is UpdateInstallActivityDecision.Prepare -> {
                pendingVersionName = decision.versionName
            }
            UpdateInstallActivityDecision.WaitForResult -> {
                installerLaunched = true
            }
            is UpdateInstallActivityDecision.Reject -> {
                resultHandled = true
                if (pending != null && ownsPendingRequest()) {
                    val version = pendingVersionName ?: pending.versionName
                    revokeGrantedUriIfOwned()
                    UpdateManager.onInstallCancelled(this, pending.requestId, version)
                }
                setResult(RESULT_CANCELED)
                finish()
            }
        }
        if (!isFinishing) {
            lifecycle.addObserver(LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    recordCurrentTask()
                    handleResumed()
                }
            })
        }
    }

    private fun recordCurrentTask() {
        val requestId = pendingRequestId ?: return
        val currentTaskId = taskId
        if (currentTaskId <= 0) return
        UpdateInstallStore.recordTaskId(this, requestId, currentTaskId)
    }

    private fun handleResumed() {
        if (isFinishing || isDestroyed) return
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        val requestOwned = ownsPendingRequest()
        if (returnToMainPending) {
            if (!requestOwned) {
                abandonStale()
                return
            }
            if (!isTrustedReplacementReached()) {
                finishWithFailure("Update install failed: Installed version could not be confirmed")
                return
            }
            returnToMainFromResumed()
            return
        }
        if (isTrustedReplacementReached()) {
            if (requestOwned) {
                returnToMainFromResumed()
            } else {
                abandonStale()
            }
            return
        }
        if (resultHandled) return

        if (!installerLaunched && pendingVersionName != null && verificationJob?.isActive != true) {
            startVerification(pendingVersionName!!)
        }

        if (installerLaunched && !resultHandled) {
            window.decorView.postDelayed(resumeFallback, RETURN_RESULT_GRACE_MS)
        }
    }

    override fun onPause() {
        recordCurrentTask()
        window.decorView.removeCallbacks(resumeFallback)
        verificationJob?.cancel()
        verificationJob = null
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(KEY_INSTALLER_LAUNCHED, installerLaunched)
        outState.putBoolean(KEY_RESULT_HANDLED, resultHandled)
        outState.putBoolean(KEY_RETURN_TO_MAIN, returnToMainPending)
        pendingVersionName?.let { outState.putString(KEY_VERSION_NAME, it) }
        pendingRequestId?.let { outState.putString(KEY_REQUEST_ID, it) }
        grantedUriString?.let { outState.putString(KEY_URI, it) }
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        window.decorView.removeCallbacks(resumeFallback)
        verificationJob?.cancel()
        verificationJob = null
        if (UpdateInstallPolicy.shouldCleanupOnFinish(
                isFinishing = isFinishing,
                resultHandled = resultHandled,
                requestOwned = ownsPendingRequest(),
            )
        ) {
            val version = pendingVersionName ?: UpdateInstallStore.read(this)?.versionName
            val requestId = pendingRequestId
            resultHandled = true
            if (requestId != null) {
                revokeGrantedUriIfOwned()
                UpdateManager.onInstallCancelled(this, requestId, version)
            }
        }
        super.onDestroy()
    }

    private fun startVerification(versionName: String) {
        if (!ownsPendingRequest()) {
            abandonStale()
            return
        }
        verificationJob?.cancel()
        verificationJob = lifecycleScope.launch {
            val verification = try {
                UpdateManager.verifyPendingInstall(applicationContext, versionName)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "verifyPendingInstall", e)
                UpdateInstallVerification.Failed("Update verification failed")
            }
            if (!isActive || isFinishing || resultHandled) return@launch
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@launch
            if (!ownsPendingRequest()) {
                abandonStale()
                return@launch
            }
            when (verification) {
                is UpdateInstallVerification.Failed ->
                    finishWithFailure(verification.message)
                is UpdateInstallVerification.Ready -> {
                    if (!ApkInstaller.hasInstallPermission(this@UpdateInstallActivity)) {
                        finishWithFailure(
                            "Update install failed: Allow installing updates to continue",
                        )
                        return@launch
                    }
                    when (
                        val intentResult = ApkInstaller.buildInstallerIntent(
                            this@UpdateInstallActivity,
                            verification.apkFile,
                        )
                    ) {
                        is InstallerIntentResult.Failed -> finishWithFailure(
                            "Update install failed: ${intentResult.message}",
                        )
                        is InstallerIntentResult.Ready -> launchInstaller(
                            versionName = versionName,
                            intent = intentResult.intent,
                            uri = intentResult.uri,
                        )
                    }
                }
            }
        }
    }

    private fun launchInstaller(versionName: String, intent: Intent, uri: Uri) {
        if (!UpdateInstallPolicy.canLaunchInstaller(
                isResumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED),
                isFinishing = isFinishing,
                resultHandled = resultHandled,
                requestOwned = ownsPendingRequest(),
            )
        ) {
            if (!resultHandled && !isFinishing && !ownsPendingRequest()) abandonStale()
            return
        }
        val pending = UpdateInstallStore.read(this)
        if (pending == null || pending.requestId != pendingRequestId) {
            abandonStale()
            return
        }
        if (pending.versionName != versionName) {
            abandonStale()
            return
        }
        if (pending.installerLaunched) {
            installerLaunched = true
            window.decorView.postDelayed(resumeFallback, RETURN_RESULT_GRACE_MS)
            return
        }
        if (!UpdateInstallPolicy.isPendingFresh(pending.requestedAtMillis, System.currentTimeMillis())) {
            finishWithFailure("Update install failed: Pending update expired")
            return
        }
        val targetVersion = SemVer.parse(versionName)
        val runningVersion = SemVer.parse(BuildConfig.VERSION_NAME)
        if (targetVersion == null || (runningVersion != null && targetVersion <= runningVersion)) {
            finishWithFailure("Update install failed: Update is no longer newer than the installed version")
            return
        }
        if (!ApkInstaller.hasInstallPermission(this)) {
            finishWithFailure("Update install failed: Allow installing updates to continue")
            return
        }
        if (!UpdateInstallStore.markInstallerLaunched(this, pending.requestId)) {
            if (!ownsPendingRequest()) {
                abandonStale()
            } else {
                finishWithFailure("Update install failed: Unable to prepare update install")
            }
            return
        }
        if (!UpdateRelaunchStore.write(this, versionName)) {
            finishWithFailure("Update install failed: Unable to prepare update install")
            return
        }
        pendingVersionName = versionName
        grantedUriString = uri.toString()
        installerLaunched = true
        try {
            installerLauncher.launch(intent)
        } catch (e: Exception) {
            Log.e(TAG, "launchInstaller", e)
            installerLaunched = false
            finishWithFailure(
                "Update install failed: Unable to open system package installer",
            )
        }
    }

    private fun finishWithFailure(message: String) {
        if (resultHandled && !returnToMainPending) return
        if (!ownsPendingRequest()) {
            abandonStale()
            return
        }
        resultHandled = true
        returnToMainPending = false
        verificationJob?.cancel()
        window.decorView.removeCallbacks(resumeFallback)
        revokeGrantedUriIfOwned()
        val requestId = pendingRequestId ?: return
        UpdateManager.onInstallFailed(this, requestId, message)
        setResult(RESULT_CANCELED)
        finish()
    }

    private fun handleInstallerResult(resultCode: Int) {
        if (resultHandled) return
        resultHandled = true
        verificationJob?.cancel()
        window.decorView.removeCallbacks(resumeFallback)
        if (!ownsPendingRequest()) {
            grantedUriString = null
            setResult(RESULT_CANCELED)
            finish()
            return
        }
        val version = pendingVersionName ?: UpdateInstallStore.read(this)?.versionName
        val versionMatches = isTrustedReplacementReached()
        val outcome = UpdateInstallPolicy.outcomeForResult(resultCode, versionMatches)
        if (outcome == UpdateInstallOutcome.Installed) {
            returnToMainPending = true
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                returnToMainFromResumed()
            }
            return
        }
        revokeGrantedUriIfOwned()
        val requestId = pendingRequestId ?: return
        when (outcome) {
            UpdateInstallOutcome.Cancelled -> {
                UpdateManager.onInstallCancelled(this, requestId, version)
                setResult(RESULT_CANCELED)
            }
            UpdateInstallOutcome.Failed -> {
                UpdateManager.onInstallFailed(
                    this,
                    requestId,
                    "Update install failed: Package installer did not complete the update",
                )
                setResult(RESULT_CANCELED)
            }
            UpdateInstallOutcome.Installed -> Unit
        }
        finish()
    }

    private fun returnToMainFromResumed() {
        if (returnToMainHandled) return
        val canReturn = UpdateInstallPolicy.canReturnToMain(
            isResumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED),
            isFinishing = isFinishing,
            requestOwned = ownsPendingRequest(),
        )
        if (!canReturn) {
            if (!ownsPendingRequest() && !isFinishing) abandonStale()
            return
        }
        returnToMainHandled = true
        returnToMainPending = false
        resultHandled = true
        verificationJob?.cancel()
        window.decorView.removeCallbacks(resumeFallback)
        revokeGrantedUriIfOwned()
        val requestId = pendingRequestId
        val launched = UpdateMainLauncher.launch(this)
        if (requestId != null) UpdateManager.onInstallSucceeded(this, requestId)
        if (launched) {
            UpdateRelaunchStore.clear(this)
            setResult(RESULT_OK)
        }
        finish()
    }

    private fun abandonStale() {
        if (returnToMainHandled) return
        returnToMainPending = false
        resultHandled = true
        verificationJob?.cancel()
        window.decorView.removeCallbacks(resumeFallback)
        grantedUriString = null
        setResult(RESULT_CANCELED)
        finish()
    }

    private fun isTrustedReplacementReached(): Boolean {
        if (!installerLaunched) return false
        val target = pendingVersionName ?: UpdateInstallStore.read(this)?.versionName ?: return false
        pendingVersionName = target
        return UpdateInstallPolicy.isTrustedReplacement(
            pendingVersionName = target,
            installedVersionName = readInstalledVersionName(),
            runningVersionName = BuildConfig.VERSION_NAME,
        )
    }

    private fun ownsPendingRequest(): Boolean =
        UpdateInstallPolicy.isRequestOwner(
            pendingRequestId,
            UpdateInstallStore.read(this)?.requestId,
        )

    private fun readInstalledVersionName(): String? = runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageInfo(
                packageName,
                PackageManager.PackageInfoFlags.of(0),
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0)
        }
        info.versionName
    }.getOrNull()

    private fun revokeGrantedUriIfOwned() {
        if (!ownsPendingRequest()) {
            grantedUriString = null
            return
        }
        val raw = grantedUriString ?: return
        grantedUriString = null
        val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: return
        if (uri.authority != ApkInstaller.fileProviderAuthority(this)) return
        ApkInstaller.revokeReadPermission(this, uri)
    }

    private fun applyLocalWindowStyling() {
        val isLight = Theme.currentOption(this) == ThemeOption.LIGHT
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = isLight
            isAppearanceLightNavigationBars = isLight
        }
        window.setBackgroundDrawable(ColorDrawable(Theme.colors.background.toArgb()))
    }

    companion object {
        private const val TAG = "UpdateInstallActivity"
        private const val KEY_INSTALLER_LAUNCHED = "installer_launched"
        private const val KEY_RESULT_HANDLED = "result_handled"
        private const val KEY_RETURN_TO_MAIN = "return_to_main"
        private const val KEY_VERSION_NAME = "version_name"
        private const val KEY_REQUEST_ID = "request_id"
        private const val KEY_URI = "uri"
        private const val RETURN_RESULT_GRACE_MS = 600L
    }
}

@Composable
private fun UpdateInstallLoading() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Theme.colors.background),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            CircularProgressIndicator(
                color = Theme.colors.primary,
                trackColor = Theme.colors.border,
                strokeWidth = 3.dp,
            )
            Text(
                text = stringResource(R.string.update_install_loading),
                color = Theme.colors.primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.W700,
                fontFamily = InterVariable,
            )
        }
    }
}
