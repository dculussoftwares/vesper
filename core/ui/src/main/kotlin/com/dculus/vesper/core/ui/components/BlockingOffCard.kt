package com.dculus.vesper.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dculus.vesper.core.ui.R
import com.dculus.vesper.core.ui.theme.VesperTheme

const val BLOCKING_OFF_CARD_TAG = "blocking_off_card"
const val BLOCKING_OFF_BUTTON_TAG = "blocking_off_button"

/** Warns that a block is set but nothing can enforce it, with one button to the permissions screen. */
@Composable
fun BlockingOffCard(
    onFinishSetup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    V5Card(modifier.fillMaxWidth().testTag(BLOCKING_OFF_CARD_TAG)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.sf_blocking_off_title),
                    style = VesperTheme.type.bodyL,
                    color = VesperTheme.colors.destructive,
                )
                Text(
                    stringResource(R.string.sf_blocking_off_body),
                    style = VesperTheme.type.body,
                    color = VesperTheme.colors.textSecondary,
                )
            }
            PillButton(
                text = stringResource(R.string.sf_blocking_off_button),
                onClick = onFinishSetup,
                size = PillButtonSize.Compact,
                modifier = Modifier.testTag(BLOCKING_OFF_BUTTON_TAG),
            )
        }
    }
}

@Preview(widthDp = 390)
@Composable
internal fun BlockingOffCardPreview() {
    V5PreviewSurface(gradient = false) { BlockingOffCard(onFinishSetup = {}) }
}
