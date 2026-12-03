@file:Suppress("MagicNumber")

package com.dculus.vesper.analytics

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dculus.vesper.R
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.PillButtonSize
import com.dculus.vesper.core.ui.components.PillButtonVariant
import com.dculus.vesper.core.ui.theme.V5Screen
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.dculus.vesper.core.ui.theme.v5NavigationBarPadding
import com.dculus.vesper.core.ui.theme.v5StatusBarPadding

internal const val CONSENT_SHARE_TAG = "consent_share"
internal const val CONSENT_DECLINE_TAG = "consent_decline"

/**
 * Asked once, on the first start after install or after the update that added analytics. "Share" is the
 * highlighted choice, but nothing is sent unless it is tapped. Both answers are a single tap; Account changes it.
 */
@Composable
internal fun ConsentScreen(
    onShare: () -> Unit,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VesperTheme.colors
    val type = VesperTheme.type
    V5Screen(darkContent = false, modifier = modifier) {
        BoxWithConstraints(Modifier.matchParentSize()) {
            val minHeight = maxHeight
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = minHeight)
                    .v5StatusBarPadding(extra = 24.dp)
                    .v5NavigationBarPadding(extra = 24.dp)
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    stringResource(R.string.consent_title),
                    style = type.headline.copy(fontSize = 36.sp, lineHeight = 37.8.sp),
                    color = colors.ink,
                )
                Text(
                    stringResource(R.string.consent_body),
                    style = type.body.copy(lineHeight = 21.75.sp),
                    color = colors.textSecondary,
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(colors.surface)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    ConsentSection(R.string.consent_sent_label, R.string.consent_sent)
                    ConsentSection(R.string.consent_never_label, R.string.consent_never)
                    ConsentSection(R.string.consent_open_label, R.string.consent_open)
                }
                Column(
                    Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom),
                ) {
                    PillButton(
                        text = stringResource(R.string.consent_share),
                        onClick = onShare,
                        variant = PillButtonVariant.Primary,
                        size = PillButtonSize.Large,
                        modifier = Modifier.testTag(CONSENT_SHARE_TAG),
                    )
                    PillButton(
                        text = stringResource(R.string.consent_decline),
                        onClick = onDecline,
                        variant = PillButtonVariant.Text,
                        size = PillButtonSize.Medium,
                        modifier = Modifier.testTag(CONSENT_DECLINE_TAG),
                    )
                    Text(
                        stringResource(R.string.consent_footer),
                        style = type.body.copy(fontSize = 13.sp),
                        color = colors.textSecondary,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
            }
        }
    }
}

@Composable
private fun ConsentSection(
    label: Int,
    body: Int,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            stringResource(label),
            style = VesperTheme.type.body.copy(fontWeight = FontWeight.Bold),
            color = VesperTheme.colors.ink,
        )
        Text(stringResource(body), style = VesperTheme.type.body, color = VesperTheme.colors.ink)
    }
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
internal fun ConsentScreenPreview() {
    ConsentScreen(onShare = {}, onDecline = {})
}
