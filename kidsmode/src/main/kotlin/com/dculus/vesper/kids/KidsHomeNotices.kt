package com.dculus.vesper.kids

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.PillButtonSize
import com.dculus.vesper.core.ui.components.V5Card
import com.dculus.vesper.core.ui.theme.VesperTheme
import timber.log.Timber

/** A card that explains one thing that can stop blocking in the background, with a button to what fixes it. */
@Composable
internal fun NoticeCard(
    @StringRes title: Int,
    body: String,
    @StringRes button: Int,
    tag: String,
    onClick: () -> Unit,
) {
    V5Card(Modifier.fillMaxWidth().testTag(tag), padding = 16.dp) {
        Text(stringResource(title), style = VesperTheme.type.cardTitle, color = VesperTheme.colors.ink)
        Text(
            body,
            style = VesperTheme.type.body,
            color = VesperTheme.colors.textSecondary,
            modifier = Modifier.padding(top = VesperTheme.spacing.gap4),
        )
        PillButton(
            text = stringResource(button),
            onClick = onClick,
            size = PillButtonSize.Medium,
            modifier = Modifier.fillMaxWidth().padding(top = VesperTheme.spacing.gap14),
        )
    }
}

/** Starts [intent], or logs when this phone has no screen for it (settings screens differ by maker). */
internal fun Context.openSafely(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Timber.w(e, "No activity for %s", intent.action)
    }
}
