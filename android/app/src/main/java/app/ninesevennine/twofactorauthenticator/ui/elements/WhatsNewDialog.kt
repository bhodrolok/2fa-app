package app.ninesevennine.twofactorauthenticator.ui.elements

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import app.ninesevennine.twofactorauthenticator.BuildConfig
import app.ninesevennine.twofactorauthenticator.R
import app.ninesevennine.twofactorauthenticator.features.Theme
import app.ninesevennine.twofactorauthenticator.features.whatsnew.PackageTimestamps
import app.ninesevennine.twofactorauthenticator.features.whatsnew.WhatsNewGroup
import app.ninesevennine.twofactorauthenticator.features.whatsnew.WhatsNewNotes
import app.ninesevennine.twofactorauthenticator.features.whatsnew.WhatsNewPolicy
import app.ninesevennine.twofactorauthenticator.features.whatsnew.WhatsNewStore
import app.ninesevennine.twofactorauthenticator.ui.InterVariable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun WhatsNewHost() {
    if (BuildConfig.FLAVOR != "standard") return

    val context = LocalContext.current
    val currentVersion = BuildConfig.VERSION_NAME
    val notes = curatedNotes()
    val store = remember(context) { WhatsNewStore(context) }

    var resolved by remember(currentVersion) { mutableStateOf(false) }
    var visible by remember(currentVersion) { mutableStateOf(false) }

    LaunchedEffect(currentVersion) {
        if (resolved) return@LaunchedEffect

        val resolution = withContext(Dispatchers.IO) {
            WhatsNewPolicy.resolve(
                isStandardFlavor = true,
                currentVersion = currentVersion,
                persistedVersion = store.readVersion(),
                timestamps = readPackageTimestamps(context),
                hasNotes = !notes.isEmpty(),
            )
        }

        resolution.persistVersion?.let { version ->
            withContext(Dispatchers.IO) { store.writeVersion(version) }
        }

        visible = resolution.showDialog
        resolved = true
    }

    if (!resolved || !visible) return

    WhatsNewDialog(
        versionName = currentVersion,
        notes = notes,
        onDismiss = {
            if (visible) {
                visible = false
                WhatsNewPolicy.dismissalMarker(currentVersion)?.let { version ->
                    store.writeVersion(version)
                }
            }
        },
    )
}

// Update WHATS_NEW_VERSION together with the curated notes for each release.
private const val WHATS_NEW_VERSION = "1.2.5"

@Composable
private fun curatedNotes(): WhatsNewNotes {
    if (BuildConfig.VERSION_NAME != WHATS_NEW_VERSION) return WhatsNewNotes()

    return WhatsNewNotes(
        new = listOf(
            stringResource(R.string.whats_new_item_update_notification),
        ),
        improvements = listOf(
            stringResource(R.string.whats_new_item_install_without_notifications),
        ),
    )
}

@Composable
private fun WhatsNewDialog(
    versionName: String,
    notes: WhatsNewNotes,
    onDismiss: () -> Unit,
) {
    val title = stringResource(R.string.whats_new_title, versionName)
    val shape = RoundedCornerShape(24.dp)
    val sections = notes.grouped()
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
                .padding(start = 24.dp, top = 12.dp, end = 12.dp, bottom = 20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                    color = Theme.colors.primary,
                    fontSize = 18.sp,
                    fontFamily = InterVariable,
                    fontWeight = FontWeight.W700,
                )

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp),
                    colors = IconButtonDefaults.iconButtonColors(
                        contentColor = Theme.colors.primary,
                    ),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.mi_close),
                        contentDescription = stringResource(R.string.whats_new_close),
                        modifier = Modifier.size(24.dp),
                        tint = Theme.colors.primary,
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(end = 12.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                sections.forEachIndexed { index, (group, items) ->
                    if (index > 0) {
                        Spacer(modifier = Modifier.height(16.dp))
                    }

                    Text(
                        text = stringResource(group.titleRes()),
                        color = Theme.colors.primary,
                        fontSize = 14.sp,
                        fontFamily = InterVariable,
                        fontWeight = FontWeight.W700,
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    items.forEach { item ->
                        WhatsNewBullet(item)
                    }
                }
            }
        }
    }
}

@Composable
private fun WhatsNewBullet(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp),
    ) {
        Box(
            modifier = Modifier
                .padding(top = 7.dp, end = 8.dp)
                .size(4.dp)
                .clip(CircleShape)
                .background(Theme.colors.secondary),
        )

        Text(
            text = text,
            modifier = Modifier.weight(1f),
            color = Theme.colors.primary,
            fontSize = 14.sp,
            fontFamily = InterVariable,
            fontWeight = FontWeight.Normal,
            lineHeight = 20.sp,
        )
    }
}

private fun WhatsNewGroup.titleRes(): Int = when (this) {
    WhatsNewGroup.NEW -> R.string.whats_new_section_new
    WhatsNewGroup.FIXES -> R.string.whats_new_section_fixes
    WhatsNewGroup.IMPROVEMENTS -> R.string.whats_new_section_improvements
}

private fun readPackageTimestamps(context: Context): PackageTimestamps {
    val info = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
    } catch (_: Exception) {
        null
    } ?: return PackageTimestamps(0L, 0L)

    return PackageTimestamps(
        firstInstallTime = info.firstInstallTime,
        lastUpdateTime = info.lastUpdateTime,
    )
}
