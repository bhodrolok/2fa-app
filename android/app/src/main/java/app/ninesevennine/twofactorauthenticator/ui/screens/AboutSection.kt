package app.ninesevennine.twofactorauthenticator.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ninesevennine.twofactorauthenticator.R
import app.ninesevennine.twofactorauthenticator.features.Theme
import app.ninesevennine.twofactorauthenticator.ui.InterVariable
import app.ninesevennine.twofactorauthenticator.ui.elements.RoundedButton
import app.ninesevennine.twofactorauthenticator.ui.elements.SectionButton
import app.ninesevennine.twofactorauthenticator.ui.elements.SectionGroup
import kotlin.math.roundToInt

@Composable
fun AboutSection(
    installedVersionName: String,
    updateState: AboutUpdateState,
    onCheckForUpdates: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
    onOpenRepository: () -> Unit,
    updatesSupported: Boolean = true,
) {
    SectionGroup(
        modifier = Modifier.padding(16.dp),
        title = stringResource(R.string.screen_settings_about)
    ) {
        AboutVersionRow(installedVersionName)

        if (updatesSupported) {
            val isChecking = updateState is AboutUpdateState.Checking
            val isDownloading = updateState is AboutUpdateState.Downloading
            val checkUpdatesSecondaryText = when (updateState) {
                AboutUpdateState.Idle ->
                    stringResource(R.string.screen_settings_about_check_updates_idle)
                AboutUpdateState.Checking ->
                    stringResource(R.string.screen_settings_about_checking)
                AboutUpdateState.UpToDate ->
                    stringResource(R.string.screen_settings_about_up_to_date)
                is AboutUpdateState.UpdateAvailable ->
                    stringResource(R.string.screen_settings_about_update_available_short)
                is AboutUpdateState.Downloading ->
                    stringResource(R.string.screen_settings_about_downloading)
                is AboutUpdateState.ReadyToInstall ->
                    stringResource(R.string.screen_settings_about_ready_to_install_short)
                is AboutUpdateState.Error ->
                    stringResource(R.string.screen_settings_about_error_short)
            }

            if (isChecking || isDownloading) {
                AboutUpdateStatusRow(
                    painter = painterResource(
                        if (isDownloading) R.drawable.mi_download else R.drawable.mi_refresh
                    ),
                    primaryText = stringResource(R.string.screen_settings_about_check_updates),
                    secondaryText = checkUpdatesSecondaryText
                )
            } else {
                SectionButton(
                    painter = painterResource(R.drawable.mi_refresh),
                    tint = Theme.colors.primary,
                    primaryText = stringResource(R.string.screen_settings_about_check_updates),
                    secondaryText = checkUpdatesSecondaryText
                ) {
                    onCheckForUpdates()
                }
            }

            when (updateState) {
                is AboutUpdateState.UpdateAvailable -> AboutUpdatePanel(
                    title = stringResource(
                        R.string.screen_settings_about_update_available,
                        updateState.versionName
                    ),
                    body = updateState.changelogSnippet,
                    actionText = stringResource(R.string.screen_settings_about_download_update),
                    onAction = onDownloadUpdate
                )

                is AboutUpdateState.Downloading -> AboutDownloadProgressPanel(updateState.progress)

                is AboutUpdateState.ReadyToInstall -> AboutUpdatePanel(
                    title = stringResource(
                        R.string.screen_settings_about_ready_to_install,
                        updateState.versionName
                    ),
                    body = stringResource(R.string.screen_settings_about_ready_to_install_body),
                    actionText = stringResource(R.string.screen_settings_about_install_update),
                    onAction = onInstallUpdate
                )

                is AboutUpdateState.Error -> AboutUpdatePanel(
                    title = stringResource(R.string.screen_settings_about_error_title),
                    body = updateState.message,
                    actionText = stringResource(R.string.screen_settings_about_retry),
                    onAction = onCheckForUpdates,
                    isError = true
                )

                AboutUpdateState.Idle,
                AboutUpdateState.Checking,
                AboutUpdateState.UpToDate -> Unit
            }
        }

        SectionButton(
            painter = painterResource(R.drawable.mi_file_copy),
            tint = Theme.colors.primary,
            primaryText = stringResource(R.string.screen_settings_about_repository),
            secondaryText = stringResource(R.string.screen_settings_about_repository_secondary),
            onClick = onOpenRepository
        )
    }
}

@Composable
private fun AboutUpdateStatusRow(
    painter: Painter,
    primaryText: String,
    secondaryText: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = 8.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            painter = painter,
            contentDescription = null,
            modifier = Modifier.size(36.dp),
            tint = Theme.colors.primary
        )

        Column(modifier = Modifier.padding(top = 2.dp, bottom = 4.dp).weight(1f)) {
            Text(
                text = primaryText,
                color = Theme.colors.primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.W700,
                fontFamily = InterVariable,
                overflow = TextOverflow.MiddleEllipsis,
                maxLines = 2
            )

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = secondaryText,
                color = Theme.colors.secondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Normal,
                fontFamily = InterVariable,
                overflow = TextOverflow.MiddleEllipsis,
                maxLines = 2
            )
        }

        Spacer(modifier = Modifier.size(28.dp))
    }
}

@Composable
private fun AboutVersionRow(installedVersionName: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            painter = painterResource(R.drawable.mi_package_2),
            contentDescription = null,
            modifier = Modifier.size(36.dp),
            tint = Theme.colors.primary
        )

        Column(modifier = Modifier.padding(top = 2.dp, bottom = 4.dp).weight(1f)) {
            Text(
                text = stringResource(R.string.screen_settings_about_installed_version),
                color = Theme.colors.primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.W700,
                fontFamily = InterVariable,
                overflow = TextOverflow.MiddleEllipsis,
                maxLines = 2
            )

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = installedVersionName,
                color = Theme.colors.secondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Normal,
                fontFamily = InterVariable,
                overflow = TextOverflow.MiddleEllipsis,
                maxLines = 2
            )
        }
    }
}

@Composable
private fun AboutUpdatePanel(
    title: String,
    body: String,
    actionText: String,
    onAction: () -> Unit,
    isError: Boolean = false,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
    ) {
        Text(
            text = title,
            color = if (isError) Theme.colors.veryWeak else Theme.colors.primary,
            fontSize = 14.sp,
            fontWeight = FontWeight.W700,
            fontFamily = InterVariable
        )

        if (body.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = body,
                color = Theme.colors.secondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Normal,
                fontFamily = InterVariable,
                overflow = TextOverflow.Ellipsis,
                maxLines = 6
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        RoundedButton(
            modifier = Modifier.fillMaxWidth(),
            text = actionText,
            onClick = onAction
        )
    }
}

@Composable
private fun AboutDownloadProgressPanel(progress: Float) {
    val clamped = progress.coerceIn(0f, 1f)
    val progressPercent = (clamped * 100).roundToInt()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
    ) {
        Text(
            text = stringResource(R.string.screen_settings_about_downloading),
            color = Theme.colors.primary,
            fontSize = 14.sp,
            fontWeight = FontWeight.W700,
            fontFamily = InterVariable
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = stringResource(
                R.string.screen_settings_about_downloading_progress,
                progressPercent
            ),
            color = Theme.colors.secondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Normal,
            fontFamily = InterVariable
        )

        Spacer(modifier = Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Theme.colors.border)
                .semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(clamped, 0f..1f)
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped)
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Theme.colors.primary)
            )
        }
    }
}
