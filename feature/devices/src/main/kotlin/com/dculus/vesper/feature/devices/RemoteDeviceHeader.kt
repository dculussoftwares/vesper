@file:Suppress("MagicNumber")

package com.dculus.vesper.feature.devices

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dculus.vesper.core.ui.charts.SmoothAreaChart
import com.dculus.vesper.core.ui.charts.dayAxisLabels
import com.dculus.vesper.core.ui.components.GlowCard
import com.dculus.vesper.core.ui.components.Numeral
import com.dculus.vesper.core.ui.components.OnlinePill
import com.dculus.vesper.core.ui.components.RoundIconButton
import com.dculus.vesper.core.ui.icons.V5Icons
import com.dculus.vesper.core.ui.text.usageDuration
import com.dculus.vesper.core.ui.theme.V5Gradients
import com.dculus.vesper.core.ui.theme.VesperTheme
import java.util.Locale

@Composable
internal fun Header(
    ready: RemoteUiState.Ready?,
    onBack: () -> Unit,
    onRename: () -> Unit,
) {
    val c = VesperTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIconButton(V5Icons.back, stringResource(R.string.link_back), onBack, Modifier.testTag(LINK_BACK_TAG))
        if (ready != null) {
            val device = ready.device
            Column(Modifier.weight(1f).clickable(role = Role.Button, onClick = onRename)) {
                Text(
                    device.name,
                    style = VesperTheme.type.cardTitle.copy(fontSize = 22.sp),
                    color = c.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                subtitle(ready)?.let {
                    Text(
                        it,
                        style = VesperTheme.type.body.copy(fontSize = 13.sp),
                        color = c.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag(REMOTE_STATUS_TAG),
                    )
                }
            }
            OnlinePill(online = device.online)
        }
    }
}

/** "Pixel 7a · 74% battery"; an offline phone also says when it was last seen. */
@Composable
private fun subtitle(ready: RemoteUiState.Ready): String? {
    val device = ready.device
    val parts = mutableListOf<String>()
    if (device.model.isNotBlank()) parts += device.model
    device.battery?.let { parts += stringResource(R.string.remote_battery, it) }
    if (!device.online) lastSeenText(device.lastSeen)?.let { parts += it }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

private fun clock(mins: Int) = String.format(Locale.ROOT, "%d:%02d", mins / 60, mins % 60)

private const val HOUR_CHART_MAX_MINS = 25

@Composable
internal fun Hero(ready: RemoteUiState.Ready) {
    val white = VesperTheme.colors.onGradient
    val total = ready.todayMins ?: 0
    GlowCard(
        V5Gradients.brand,
        Modifier.fillMaxWidth().testTag(REMOTE_HERO_TAG),
        padding = 0.dp,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 20.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.remote_hero_title), style = VesperTheme.type.label, color = white)
            Box(Modifier.heightIn(min = 56.dp), contentAlignment = Alignment.Center) {
                Numeral(clock(total), LocalResources.current.usageDuration(total), fontSize = 72.sp, color = white)
            }
            val using = ready.device.currentApp?.takeIf { ready.device.online }
            if (using != null) {
                Text(
                    stringResource(R.string.remote_hero_using, using),
                    style = VesperTheme.type.label.copy(fontSize = 15.sp),
                    color = white,
                    textAlign = TextAlign.Center,
                )
            }
            ready.device.hourlyMins?.let {
                SmoothAreaChart(
                    values = it,
                    max = HOUR_CHART_MAX_MINS,
                    axisLabels = dayAxisLabels(),
                    contentDescription = stringResource(R.string.remote_dots_description),
                    modifier = Modifier.padding(horizontal = 6.dp),
                    highlightIndex =
                        LocalNow.current
                            .let { now -> remember { now().atZone(java.time.ZoneId.systemDefault()).hour } },
                )
            }
        }
    }
}
