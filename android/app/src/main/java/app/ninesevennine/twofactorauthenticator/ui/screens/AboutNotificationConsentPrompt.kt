package app.ninesevennine.twofactorauthenticator.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import app.ninesevennine.twofactorauthenticator.R
import app.ninesevennine.twofactorauthenticator.features.Theme
import app.ninesevennine.twofactorauthenticator.ui.InterVariable

@Composable
fun AboutNotificationConsentPrompt(
    onAllow: () -> Unit,
    onDismiss: () -> Unit,
) {
    val title = stringResource(R.string.screen_settings_about_notifications_title)
    val shape = RoundedCornerShape(24.dp)
    val configuration = LocalConfiguration.current
    val maxCardWidth = minOf(512.dp, configuration.screenWidthDp.dp - 32.dp)
    val maxCardHeight = configuration.screenHeightDp.dp * 0.85f

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            securePolicy = SecureFlagPolicy.SecureOn,
            usePlatformDefaultWidth = false,
            windowTitle = title,
        ),
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = maxCardWidth)
                .fillMaxWidth()
                .heightIn(max = maxCardHeight)
                .clip(shape)
                .background(Theme.colors.surface, shape)
                .border(1.dp, Theme.colors.border, shape)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
        ) {
            Text(
                text = title,
                color = Theme.colors.primary,
                fontSize = 18.sp,
                fontFamily = InterVariable,
                fontWeight = FontWeight.W700,
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.screen_settings_about_notifications_body),
                color = Theme.colors.primary,
                fontSize = 14.sp,
                fontFamily = InterVariable,
                fontWeight = FontWeight.Normal,
            )

            Spacer(modifier = Modifier.height(24.dp))

            val actionShape = RoundedCornerShape(24.dp)
            val actionPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
            val actionBorder = BorderStroke(1.dp, Theme.colors.border)

            Button(
                onClick = onAllow,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shape = actionShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Theme.colors.surface,
                    contentColor = Theme.colors.primary,
                ),
                border = actionBorder,
                contentPadding = actionPadding,
            ) {
                Text(
                    text = stringResource(R.string.screen_settings_about_notifications_allow),
                    modifier = Modifier.fillMaxWidth(),
                    color = Theme.colors.primary,
                    fontSize = 14.sp,
                    fontFamily = InterVariable,
                    fontWeight = FontWeight.W700,
                    textAlign = TextAlign.Center,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shape = actionShape,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = Theme.colors.primary,
                ),
                border = actionBorder,
                contentPadding = actionPadding,
            ) {
                Text(
                    text = stringResource(R.string.screen_settings_about_notifications_continue),
                    modifier = Modifier.fillMaxWidth(),
                    color = Theme.colors.primary,
                    fontSize = 14.sp,
                    fontFamily = InterVariable,
                    fontWeight = FontWeight.W700,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
