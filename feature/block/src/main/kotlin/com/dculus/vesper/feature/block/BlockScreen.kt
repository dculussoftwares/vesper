@file:Suppress("MagicNumber", "LongMethod", "LongParameterList", "TooManyFunctions")

package com.dculus.vesper.feature.block

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dculus.vesper.core.model.Block
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.model.DEFAULT_PAUSE_SECONDS
import com.dculus.vesper.core.model.LimitPeriod
import com.dculus.vesper.core.model.Strictness
import com.dculus.vesper.core.model.TimeRange
import com.dculus.vesper.core.model.daysText
import com.dculus.vesper.core.model.isFor
import com.dculus.vesper.core.ui.charts.TickProgress
import com.dculus.vesper.core.ui.components.AppIconStack
import com.dculus.vesper.core.ui.components.BlockingOffCard
import com.dculus.vesper.core.ui.components.LoadingSpinner
import com.dculus.vesper.core.ui.components.LocalTabBarPadding
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.PillButtonVariant
import com.dculus.vesper.core.ui.components.SectionHeader
import com.dculus.vesper.core.ui.components.SegmentedPill
import com.dculus.vesper.core.ui.components.SegmentedPillSize
import com.dculus.vesper.core.ui.components.SoftPill
import com.dculus.vesper.core.ui.components.V5Card
import com.dculus.vesper.core.ui.components.V5TextField
import com.dculus.vesper.core.ui.components.V5Toggle
import com.dculus.vesper.core.ui.components.categoryAppsText
import com.dculus.vesper.core.ui.icons.V5Icons
import com.dculus.vesper.core.ui.text.daysInSentence
import com.dculus.vesper.core.ui.text.formatTime
import com.dculus.vesper.core.ui.text.formatTimeRange
import com.dculus.vesper.core.ui.text.ruleDuration
import com.dculus.vesper.core.ui.theme.V5Screen
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.dculus.vesper.core.ui.theme.fontScaledDp
import java.time.ZoneId

fun blockRowTag(id: String): String = "block_row_$id"

const val NEW_BLOCK_FAB_TAG = "block_new_fab"

/** Callbacks of the Block tab; grouped so the screen stays a stateless function of [BlockUiState]. */
data class BlockActions(
    val onSelectTarget: (BlockTarget) -> Unit = {},
    val onNewBlock: () -> Unit = {},
    val onSelectTab: (BlockTab) -> Unit = {},
    val onSetEnabled: (id: String, enabled: Boolean) -> Unit = { _, _ -> },
    val onEdit: (id: String) -> Unit = {},
    val onTemplate: (BlockTemplate) -> Unit = {},
    val onToggleAppLock: (pkg: String) -> Unit = {},
    val onFinishSetup: () -> Unit = {},
)

internal const val BLOCK_LOADING_TAG = "block_loading"
const val APPS_SEARCH_TAG = "apps_search"

/** True when [label] contains the trimmed [query], ignoring case; a blank query matches everything. */
internal fun matchesSearch(
    label: String,
    query: String,
): Boolean = query.isBlank() || label.contains(query.trim(), ignoreCase = true)

/** The line shown when a search matches no app. */
@Composable
internal fun NoAppsMatch(query: String) {
    Text(
        stringResource(R.string.block_search_no_match, query),
        style = VesperTheme.type.body,
        color = VesperTheme.colors.textSecondary,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp),
    )
}

/** The Blocks tab (v5, V5_SPEC §5): title, target pill, "New block" card, count line, block cards and the FABs. */
@Composable
fun BlockScreen(
    state: BlockUiState,
    actions: BlockActions,
    modifier: Modifier = Modifier,
) {
    V5Screen(darkContent = false, modifier = modifier) {
        val spacing = VesperTheme.spacing
        val myPhone = stringResource(R.string.block_my_phone)
        val targetName = state.selectedTarget.device?.name ?: myPhone
        val tabBarPadding = LocalTabBarPadding.current
        var query by rememberSaveable { mutableStateOf("") }
        val shownApps = remember(state.apps, query) { state.apps.filter { matchesSearch(it.label, query) } }
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding =
                PaddingValues(
                    start = spacing.screenTabs,
                    end = spacing.screenTabs,
                    // The prototype's 58 dp top padding includes its 46 dp fake status bar.
                    top = 12.dp,
                    bottom = 72.dp + tabBarPadding,
                ),
            verticalArrangement = Arrangement.spacedBy(spacing.gap12),
        ) {
            item {
                Text(
                    stringResource(R.string.block_title),
                    style = VesperTheme.type.title,
                    color = VesperTheme.colors.ink,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }
            item {
                SegmentedPill(
                    options = state.targets.map { it.device?.name ?: myPhone },
                    selectedIndex = state.targets.indexOfFirst { it.target == state.selected }.coerceAtLeast(0),
                    onSelect = { actions.onSelectTarget(state.targets[it].target) },
                )
            }
            if (state.blockingOff) {
                item(key = "blocking_off") { BlockingOffCard(actions.onFinishSetup) }
            }
            item { NewBlockCard(targetName, actions.onNewBlock) }
            item {
                SegmentedPill(
                    options =
                        listOf(
                            stringResource(R.string.block_tab_blocks),
                            stringResource(R.string.block_tab_all_apps),
                        ),
                    selectedIndex = state.tab.ordinal,
                    onSelect = { actions.onSelectTab(BlockTab.entries[it]) },
                    size = SegmentedPillSize.Medium,
                )
            }
            if (state.loading) {
                item { LoadingSpinner(Modifier.testTag(BLOCK_LOADING_TAG)) }
            } else if (state.tab == BlockTab.ALL_APPS) {
                item {
                    SectionHeader(
                        stringResource(R.string.block_apps_title),
                        stringResource(R.string.block_all_apps_sub),
                    )
                }
                item {
                    V5TextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = stringResource(R.string.block_search_apps),
                        modifier = Modifier.testTag(APPS_SEARCH_TAG),
                    )
                }
                if (shownApps.isEmpty() && query.isNotBlank()) {
                    item { NoAppsMatch(query.trim()) }
                }
                items(shownApps, key = { it.pkg }) { app -> AppRow(app) { actions.onToggleAppLock(app.pkg) } }
            } else {
                item { BlocksHeader(state.blocks) }
                items(state.blocks, key = { it.block.id }) { row ->
                    BlockCard(row, onEdit = { actions.onEdit(row.block.id) }) {
                        actions.onSetEnabled(row.block.id, it)
                    }
                }
                item {
                    SectionHeader(
                        stringResource(R.string.block_templates_title),
                        stringResource(R.string.block_templates_sub),
                    )
                }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val templates = BlockTemplate.entries.filter { it.isFor(state.selected) }
                        items(templates, key = { it.id }) { t -> TemplateCard(t) { actions.onTemplate(t) } }
                    }
                }
            }
        }
        Fabs(
            onNew = actions.onNewBlock,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = tabBarPadding + 4.dp),
        )
    }
}

/** White "New block / on {target}" card: title and [SoftPill] on the left, a 56 dp ink plus button on the right. */
@Composable
private fun NewBlockCard(
    targetName: String,
    onNew: () -> Unit,
) {
    val c = VesperTheme.colors
    val shape = RoundedCornerShape(32.dp)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .shadow(
                    12.dp,
                    shape,
                    clip = false,
                    ambientColor = c.ink.copy(alpha = 0.45f),
                    spotColor = c.ink.copy(alpha = 0.45f),
                ).clip(shape)
                .background(c.surface)
                .clickable(role = Role.Button, onClick = onNew)
                .padding(18.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(R.string.block_new_block),
                style = VesperTheme.type.heading.copy(fontSize = 26.sp, lineHeight = 27.sp),
                color = c.ink,
            )
            SoftPill(stringResource(R.string.block_new_block_on, targetName))
        }
        Box(Modifier.size(56.dp).clip(CircleShape).background(c.ink), contentAlignment = Alignment.Center) {
            Icon(V5Icons.plus, contentDescription = null, tint = c.onGradient, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun BlocksHeader(blocks: List<BlockRowUi>) {
    val sub =
        if (blocks.isEmpty()) {
            stringResource(R.string.block_empty_title)
        } else {
            pluralStringResource(
                R.plurals.block_count,
                blocks.size,
                blocks.count { it.block.enabled },
                blocks.size,
            )
        }
    SectionHeader(stringResource(R.string.block_list_title), sub)
}

/** The green "New block" pill, floating above the tab bar (prototype 464–469). */
@Composable
private fun Fabs(
    onNew: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = VesperTheme.colors
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        val pill = VesperTheme.shapes.pill
        Row(
            modifier =
                Modifier
                    .testTag(NEW_BLOCK_FAB_TAG)
                    .heightIn(min = VesperTheme.spacing.fabSize)
                    .shadow(
                        14.dp,
                        pill,
                        ambientColor = c.green.copy(alpha = 0.6f),
                        spotColor = c.green.copy(alpha = 0.6f),
                    ).clip(pill)
                    .background(c.green)
                    .clickable(role = Role.Button, onClick = onNew)
                    .padding(start = 18.dp, end = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(V5Icons.plusBold, contentDescription = null, tint = c.onGradient, modifier = Modifier.size(18.dp))
            Text(
                stringResource(R.string.block_new_block),
                style = VesperTheme.type.bodyL.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold),
                color = c.onGradient,
            )
        }
    }
}

/** One block (prototype `viewBlock`): icon stack, title, type label, switch, rule sentence and the usage meter. */
@Composable
private fun BlockCard(
    row: BlockRowUi,
    onEdit: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val c = VesperTheme.colors
    val block = row.block
    val title =
        if (block.categories.isEmpty()) {
            blockTitle(row.appLabels)
        } else {
            categoryAppsText(block.categories, (block.apps - block.categoryApps).size)
        }
    val editLabel = stringResource(R.string.block_edit_description, title)
    V5Card(
        modifier = Modifier.fillMaxWidth().alpha(if (block.enabled) 1f else 0.6f).testTag(blockRowTag(block.id)),
        radius = 32.dp,
        padding = 16.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier =
                        Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clickable(onClickLabel = editLabel, role = Role.Button, onClick = onEdit),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIconStack(
                        pkgs = row.iconApps,
                        size = 38.dp,
                        labels = block.apps.zip(row.appLabels).toMap(),
                        modifier = Modifier.padding(start = 8.dp),
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            title,
                            style = VesperTheme.type.bodyL.copy(fontSize = 16.sp),
                            color = c.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            stringResource(typeLabel(block.type)),
                            style = VesperTheme.type.body.copy(fontSize = 13.sp),
                            color = c.textSecondary,
                        )
                        if (block.strictness != Strictness.OFF) {
                            SoftPill(
                                stringResource(R.string.block_strict_tag),
                                Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
                V5Toggle(
                    checked = block.enabled,
                    onCheckedChange = onToggle,
                    modifier = Modifier.semantics { contentDescription = title },
                )
            }
            Text(
                ruleSentence(block, rememberZone()),
                style = VesperTheme.type.rule,
                color = c.ink,
                modifier = Modifier.clickable(onClickLabel = editLabel, role = Role.Button, onClick = onEdit),
            )
            row.progress?.let { Meter(block.type, it) }
        }
    }
}

@Composable
private fun Meter(
    type: BlockType,
    progress: BlockProgress,
) {
    val usedText: String
    val maxText: String
    if (type == BlockType.LIMIT) {
        usedText = stringResource(R.string.block_used_today, LocalResources.current.ruleDuration(progress.usedMins))
        maxText = LocalResources.current.ruleDuration(progress.maxMins)
    } else {
        usedText = stringResource(R.string.block_used_cycle, progress.usedMins, progress.maxMins)
        maxText = stringResource(R.string.block_max_cycle, progress.maxMins)
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TickProgress(
            fraction = progress.fraction,
            contentDescription = stringResource(R.string.block_progress_description, usedText, maxText),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val style = VesperTheme.type.body.copy(fontSize = 13.sp)
            Text(usedText, style = style, color = VesperTheme.colors.textSecondary)
            Text(maxText, style = style, color = VesperTheme.colors.textSecondary)
        }
    }
}

private fun typeLabel(type: BlockType): Int =
    when (type) {
        BlockType.LIMIT -> R.string.block_type_limit
        BlockType.CYCLE -> R.string.block_type_cycle
        BlockType.SCHEDULE -> R.string.block_type_schedule
        BlockType.NOW -> R.string.block_type_now
        BlockType.PAUSE -> R.string.block_type_pause
    }

@Composable
private fun rememberZone(): ZoneId = remember { ZoneId.systemDefault() }

/** The 22/300 sentence of a block card; the rules are in V5_SPEC §5. */
@Composable
internal fun ruleSentence(
    block: Block,
    zone: ZoneId,
): String =
    when (block.type) {
        BlockType.LIMIT -> {
            val mins = LocalResources.current.ruleDuration(block.limitMins ?: 0)
            stringResource(
                if (block.period == LimitPeriod.HOURLY) R.string.block_rule_limit_hourly else R.string.block_rule_limit,
                mins,
            )
        }

        BlockType.CYCLE -> {
            stringResource(
                R.string.block_rule_cycle,
                block.useMins ?: 0,
                LocalResources.current.ruleDuration(block.restMins ?: 0),
            )
        }

        BlockType.SCHEDULE -> {
            val range = block.range
            val times = range?.let { LocalContext.current.formatTimeRange(it) }.orEmpty()
            stringResource(R.string.block_rule_schedule, times, daysText(block))
        }

        BlockType.NOW -> {
            val ends = nowBlockEnds(block, zone)
            if (ends != null) {
                stringResource(R.string.block_rule_now, LocalContext.current.formatTime(ends))
            } else {
                stringResource(
                    R.string.block_rule_now_for,
                    LocalResources.current.ruleDuration(block.durationMins ?: 0),
                )
            }
        }

        BlockType.PAUSE -> {
            stringResource(R.string.block_rule_pause, block.pauseSecs ?: DEFAULT_PAUSE_SECONDS, daysText(block))
        }
    }

@Composable
private fun daysText(block: Block): String = LocalResources.current.daysInSentence(daysText(block.days))

@Composable
private fun templateRangeDesc(
    @StringRes text: Int,
    range: TimeRange,
): String = stringResource(text, LocalContext.current.formatTimeRange(range))

@Composable
private fun TemplateCard(
    template: BlockTemplate,
    onClick: () -> Unit,
) {
    val c = VesperTheme.colors
    val (name, desc) =
        when (template) {
            BlockTemplate.EXAM_MODE -> {
                stringResource(R.string.block_template_exam_name) to
                    templateRangeDesc(R.string.block_template_exam_desc, EXAM_MODE_RANGE)
            }

            BlockTemplate.MINDFUL_SCROLLING -> {
                stringResource(R.string.block_template_mindful_name) to
                    stringResource(R.string.block_template_mindful_desc)
            }

            BlockTemplate.STUDY_TIME -> {
                stringResource(R.string.block_template_study_name) to
                    templateRangeDesc(R.string.block_template_study_desc, STUDY_TIME_RANGE)
            }

            BlockTemplate.SOCIAL_LIMIT -> {
                stringResource(R.string.block_template_social_name) to
                    stringResource(R.string.block_template_social_desc)
            }

            BlockTemplate.BEDTIME -> {
                stringResource(R.string.block_template_bedtime_name) to
                    templateRangeDesc(R.string.block_template_bedtime_desc, BEDTIME_RANGE)
            }

            BlockTemplate.PAUSE -> {
                stringResource(R.string.block_template_pause_name) to stringResource(R.string.block_template_pause_desc)
            }
        }
    val code =
        stringResource(
            when (template.type) {
                BlockType.CYCLE -> R.string.block_template_code_cycle
                BlockType.LIMIT -> R.string.block_template_code_limit
                BlockType.PAUSE -> R.string.block_template_code_pause
                else -> R.string.block_template_code_schedule
            },
        )
    V5Card(
        modifier = Modifier.width(fontScaledDp(168.dp)).height(fontScaledDp(176.dp)),
        radius = 28.dp,
        padding = 16.dp,
        onClick = onClick,
    ) {
        Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.Bottom)) {
            Text(code, style = VesperTheme.type.tag, color = template.type.tint(c))
            Text(name, style = VesperTheme.type.cardTitle, color = c.ink)
            Text(desc, style = VesperTheme.type.body.copy(fontSize = 13.sp), color = c.textSecondary)
        }
    }
}

private fun BlockType.tint(c: com.dculus.vesper.core.ui.theme.V5Colors): Color =
    when (this) {
        BlockType.LIMIT -> c.green
        BlockType.CYCLE -> c.green
        BlockType.SCHEDULE -> c.green
        BlockType.NOW -> c.ink
        BlockType.PAUSE -> c.green
    }

@Preview(widthDp = 390, heightDp = 844)
@Composable
internal fun BlockScreenPreview() {
    BlockScreen(BlockUiState(), BlockActions())
}
