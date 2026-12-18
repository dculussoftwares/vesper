package com.dculus.vesper.core.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.PillButtonSize
import com.dculus.vesper.core.ui.components.PillButtonVariant
import com.dculus.vesper.core.ui.components.V5BottomSheet
import com.dculus.vesper.core.ui.theme.VesperTheme

/** Bottom sheet offering the update, then asking for a restart once it has downloaded. Place it in the theme. */
@Composable
fun UpdatePrompt(controller: InAppUpdateController) {
    val ui by controller.ui.collectAsState()
    UpdateSheet(
        ui = ui,
        onUpdate = controller::startUpdate,
        onLater = controller::dismiss,
        onRestart = controller::completeUpdate,
    )
}

@Composable
internal fun UpdateSheet(
    ui: UpdateUi,
    onUpdate: () -> Unit,
    onLater: () -> Unit,
    onRestart: () -> Unit,
) {
    val downloaded = ui == UpdateUi.DOWNLOADED
    V5BottomSheet(visible = ui == UpdateUi.AVAILABLE || downloaded, onDismiss = onLater) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(VesperTheme.spacing.gap8),
            verticalArrangement = Arrangement.spacedBy(VesperTheme.spacing.gap12),
        ) {
            Text(
                stringResource(if (downloaded) R.string.update_downloaded_title else R.string.update_title),
                style = VesperTheme.type.heading,
                color = VesperTheme.colors.ink,
            )
            Text(
                stringResource(if (downloaded) R.string.update_downloaded_body else R.string.update_body),
                style = VesperTheme.type.body,
                color = VesperTheme.colors.textSecondary,
            )
            PillButton(
                text = stringResource(if (downloaded) R.string.update_restart else R.string.update_action),
                onClick = if (downloaded) onRestart else onUpdate,
                size = PillButtonSize.Sheet,
            )
            PillButton(
                text = stringResource(R.string.update_later),
                onClick = onLater,
                variant = PillButtonVariant.Text,
                size = PillButtonSize.Sheet,
            )
        }
    }
}

@Preview(widthDp = 360)
@Composable
internal fun UpdateSheetAvailablePreview() {
    VesperTheme { UpdateSheet(ui = UpdateUi.AVAILABLE, onUpdate = {}, onLater = {}, onRestart = {}) }
}

@Preview(widthDp = 360)
@Composable
internal fun UpdateSheetDownloadedPreview() {
    VesperTheme { UpdateSheet(ui = UpdateUi.DOWNLOADED, onUpdate = {}, onLater = {}, onRestart = {}) }
}
