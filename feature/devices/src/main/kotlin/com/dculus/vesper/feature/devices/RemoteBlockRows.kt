@file:Suppress("MagicNumber")

package com.dculus.vesper.feature.devices

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.sync.KidsRule
import com.dculus.vesper.core.sync.KidsRuleType
import com.dculus.vesper.core.sync.RemoteBlock
import com.dculus.vesper.core.ui.components.AppIconTile
import com.dculus.vesper.core.ui.components.SectionHeader
import com.dculus.vesper.core.ui.components.V5Card
import com.dculus.vesper.core.ui.components.V5Toggle
import com.dculus.vesper.core.ui.components.daysLabel
import com.dculus.vesper.core.ui.icons.V5Icons
import com.dculus.vesper.core.ui.text.blockDisplayName
import com.dculus.vesper.core.ui.text.formatStoredTime
import com.dculus.vesper.core.ui.theme.VesperTheme

@Composable
internal fun EmptyCard(
    title: String,
    body: String,
    tag: String,
) {
    val c = VesperTheme.colors
    V5Card(Modifier.fillMaxWidth().testTag(tag), radius = 28.dp, padding = 16.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = VesperTheme.type.label.copy(fontSize = 15.sp), color = c.ink)
            Text(body, style = VesperTheme.type.body.copy(fontSize = 13.sp), color = c.textSecondary)
        }
    }
}

@Composable
internal fun BlocksHeader(onNewBlock: () -> Unit) {
    SectionHeader(stringResource(R.string.remote_blocks_title), stringResource(R.string.remote_blocks_sub)) {
        CompactPill(
            stringResource(R.string.remote_new_block),
            onClick = onNewBlock,
            modifier = Modifier.testTag(REMOTE_NEW_BLOCK_TAG),
            dark = true,
            height = 40.dp,
            icon = V5Icons.plus,
        )
    }
}

@Composable
internal fun BlockRow(
    block: RemoteBlock,
    actions: RemoteActions,
) {
    val c = VesperTheme.colors
    val name = LocalResources.current.blockDisplayName(block.rule.name)
    V5Card(
        Modifier.fillMaxWidth().testTag(remoteBlockTag(block.rule.id)).alpha(if (block.enabled) 1f else 0.6f),
        radius = 28.dp,
        padding = 0.dp,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The rule names no packages, so the tile shows the block's first letter.
            AppIconTile(block.rule.id, 34.dp, label = name)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    name,
                    style = VesperTheme.type.label.copy(fontSize = 15.sp),
                    color = c.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    ruleSummary(block.rule),
                    style = VesperTheme.type.body.copy(fontSize = 13.sp),
                    color = c.textSecondary,
                )
            }
            val label = stringResource(R.string.remote_block_toggle, name)
            V5Toggle(
                checked = block.enabled,
                onCheckedChange = { actions.onBlockEnabled(block.rule.id, it) },
                modifier = Modifier.semantics { contentDescription = label },
            )
        }
    }
}

@Composable
private fun ruleSummary(rule: KidsRule): String {
    val context = LocalContext.current
    return when (rule.type) {
        KidsRuleType.Limit -> {
            stringResource(
                if (rule.hourly) R.string.remote_rule_limit_hourly else R.string.remote_rule_limit_daily,
                rule.limitMins ?: 0,
            )
        }

        KidsRuleType.Cycle -> {
            stringResource(R.string.remote_rule_cycle, rule.useMins ?: 0, rule.restMins ?: 0)
        }

        KidsRuleType.Schedule -> {
            stringResource(
                R.string.remote_rule_schedule,
                daysLabel(DaysOfWeek(rule.days)),
                rule.start?.let { context.formatStoredTime(it) }.orEmpty(),
                rule.end?.let { context.formatStoredTime(it) }.orEmpty(),
            )
        }

        KidsRuleType.Now -> {
            stringResource(R.string.remote_rule_now, rule.durationMins ?: 0)
        }
    }
}
