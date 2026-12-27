package com.dculus.vesper.core.update

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.PillButtonSize
import com.dculus.vesper.core.ui.theme.VesperTheme

/**
 * Shows [content], or the "Update required" screen in its place while this version is too old to use. Only the app's
 * own screens are gated: blocking and the block screen keep working. Place it in the theme.
 */
@Composable
fun UpdateGate(
    controller: InAppUpdateController,
    content: @Composable () -> Unit,
) {
    val required by controller.required.collectAsState()
    if (required) UpdateRequiredScreen(onUpdate = controller::startRequiredUpdate) else content()
}

@Composable
internal fun UpdateRequiredScreen(onUpdate: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(VesperTheme.colors.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(VesperTheme.spacing.gap22),
        verticalArrangement = Arrangement.spacedBy(VesperTheme.spacing.gap12, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(R.string.update_required_title),
            style = VesperTheme.type.heading,
            color = VesperTheme.colors.ink,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.update_required_body),
            style = VesperTheme.type.body,
            color = VesperTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        PillButton(
            text = stringResource(R.string.update_action),
            onClick = onUpdate,
            size = PillButtonSize.Sheet,
        )
    }
}

@Preview(widthDp = 360, heightDp = 640)
@Composable
internal fun UpdateRequiredScreenPreview() {
    VesperTheme { UpdateRequiredScreen(onUpdate = {}) }
}
