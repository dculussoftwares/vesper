@file:Suppress("MagicNumber", "LongMethod")

package com.dculus.vesper.feature.block

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.dculus.vesper.core.model.BlockDraft
import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.model.LimitPeriod
import com.dculus.vesper.core.model.PAUSE_SECONDS
import com.dculus.vesper.core.model.RulerScale
import com.dculus.vesper.core.model.RulerScales
import com.dculus.vesper.core.model.TimeRange
import com.dculus.vesper.core.model.v5BigValue
import com.dculus.vesper.core.ui.components.GlowCard
import com.dculus.vesper.core.ui.components.RulerLabels
import com.dculus.vesper.core.ui.components.SegmentedPill
import com.dculus.vesper.core.ui.components.SegmentedPillSize
import com.dculus.vesper.core.ui.components.SegmentedPillStyle
import com.dculus.vesper.core.ui.components.TickRuler
import com.dculus.vesper.core.ui.components.TickRulerColors
import com.dculus.vesper.core.ui.text.bigValueUnit
import com.dculus.vesper.core.ui.text.formatTimeRange
import com.dculus.vesper.core.ui.text.ruleDuration
import com.dculus.vesper.core.ui.theme.V5Gradients
import com.dculus.vesper.core.ui.theme.VesperTheme

@Composable
internal fun RuleCard(
    state: WizardUiState,
    actions: WizardActions,
) {
    val draft = state.draft
    GlowCard(
        gradient = V5Gradients.brand,
        modifier = Modifier.fillMaxWidth(),
        radius = 36.dp,
        padding = 18.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (draft.type == BlockType.SCHEDULE) {
                SchedulePicker(draft.range, actions.onPreset, actions.onRange)
            } else if (draft.type == BlockType.PAUSE) {
                PausePicker(draft.pauseSecs, actions.onPauseSecs)
            } else {
                val cycleUse = state.cycleEdit == CycleEdit.USE
                if (draft.type == BlockType.CYCLE) {
                    SegmentedPill(
                        options =
                            listOf(
                                stringResource(R.string.block_wizard_seg_use, draft.use),
                                stringResource(
                                    R.string.block_wizard_seg_rest,
                                    LocalResources.current.ruleDuration(draft.rest),
                                ),
                            ),
                        selectedIndex = if (cycleUse) 0 else 1,
                        onSelect = { actions.onCycleEdit(if (it == 0) CycleEdit.USE else CycleEdit.REST) },
                        style = SegmentedPillStyle.Glass,
                        size = SegmentedPillSize.Medium,
                    )
                }
                val onChange =
                    when (draft.type) {
                        BlockType.LIMIT -> actions.onMins
                        BlockType.NOW -> actions.onNow
                        else -> actions.onCycleValue
                    }
                RulerBlock(rulerSpec(draft, cycleUse), onChange)
            }
        }
    }
}

/** The length of the pause: the big readout and one chip per choice. */
@Composable
private fun PausePicker(
    secs: Int,
    onSelect: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        RulerReadoutText(
            RulerReadout(secs.toString(), stringResource(R.string.block_wizard_pause_unit)),
            R.string.block_wizard_sub_pause,
        )
        SegmentedPill(
            options = PAUSE_SECONDS.map { stringResource(R.string.block_wizard_pause_chip, it) },
            selectedIndex = PAUSE_SECONDS.indexOf(secs),
            onSelect = { onSelect(PAUSE_SECONDS[it]) },
            style = SegmentedPillStyle.Glass,
            size = SegmentedPillSize.Medium,
        )
    }
}

private class RulerSpec(
    val value: Int,
    val scale: RulerScale,
    @StringRes val sub: Int,
    @StringRes val description: Int,
)

private fun rulerSpec(
    draft: BlockDraft,
    cycleUse: Boolean,
): RulerSpec =
    when {
        draft.type == BlockType.LIMIT -> {
            val hourly = draft.period == LimitPeriod.HOURLY
            RulerSpec(
                draft.mins,
                RulerScales.Limit,
                if (hourly) R.string.block_wizard_sub_limit_hour else R.string.block_wizard_sub_limit,
                R.string.block_wizard_ruler_limit,
            )
        }

        draft.type == BlockType.NOW -> {
            RulerSpec(draft.now, RulerScales.Now, R.string.block_wizard_sub_now, R.string.block_wizard_ruler_now)
        }

        cycleUse -> {
            RulerSpec(draft.use, RulerScales.Use, R.string.block_wizard_sub_use, R.string.block_wizard_ruler_use)
        }

        else -> {
            RulerSpec(draft.rest, RulerScales.Rest, R.string.block_wizard_sub_rest, R.string.block_wizard_ruler_rest)
        }
    }

/** The big readout (92 sp, weight 200) with its unit and sub-label, and the ruler with its min / max labels. */
@Composable
private fun RulerBlock(
    spec: RulerSpec,
    onChange: (Int) -> Unit,
) {
    val value = v5BigValue(spec.value)
    val readout = RulerReadout(value.value, LocalResources.current.bigValueUnit(value))
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        RulerReadoutText(readout, spec.sub)
        TickRuler(
            value = spec.value,
            onValueChange = onChange,
            scale = spec.scale,
            colors = TickRulerColors.onGradient(),
            contentDescription = stringResource(spec.description),
            valueDescription = LocalResources.current.ruleDuration(spec.value),
            modifier = Modifier.testTag(WIZARD_RULER_TAG),
        )
        RulerLabels(min = spec.scale.min, max = spec.scale.max)
    }
}

/** The big number of a ruler and the word for its unit. */
private data class RulerReadout(
    val big: String,
    val unit: String,
)

@Composable
private fun RulerReadoutText(
    readout: RulerReadout,
    @StringRes sub: Int,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
            Text(
                readout.big,
                style =
                    VesperTheme.type.body.copy(
                        fontSize = 92.sp,
                        fontWeight = FontWeight.ExtraLight,
                        lineHeight = 88.sp,
                        letterSpacing = (-0.04).em,
                    ),
                color = VesperTheme.colors.onGradient,
                modifier = Modifier.alignByBaseline(),
            )
            Text(
                readout.unit,
                style = VesperTheme.type.body.copy(fontSize = 24.sp, fontWeight = FontWeight.Light),
                color = VesperTheme.colors.onGradient,
                modifier = Modifier.alignByBaseline(),
            )
        }
        Text(
            stringResource(sub),
            style = VesperTheme.type.label.copy(fontSize = 15.sp),
            color = VesperTheme.colors.onGradient,
        )
    }
}

/** "Blocked from" + "{from}–{to}" (58 sp, weight 200) and the 2 x 2 preset cards. */
@Composable
private fun SchedulePicker(
    range: TimeRange,
    onPreset: (SchedulePreset) -> Unit,
    onRange: (TimeRange) -> Unit,
) {
    var picking by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SchedulePickerHeader(range)
        SchedulePreset.entries.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { preset ->
                    PresetCard(preset, selected = range.format() == preset.rangeText, onPreset, Modifier.weight(1f))
                }
            }
        }
        // v5 presets are four; the fifth, "Custom", opens the shipped from/to picker.
        CustomCard(
            selected = SchedulePreset.entries.none { range.format() == it.rangeText },
            onClick = { picking = true },
        )
    }
    if (picking) {
        TimeRangePickerDialog(
            initial = range,
            onDismiss = { picking = false },
            onConfirm = {
                picking = false
                onRange(it)
            },
        )
    }
}

/** The fifth schedule preset: "Custom · Pick times", same glass card as the four presets. */
@Composable
private fun CustomCard(
    selected: Boolean,
    onClick: () -> Unit,
) {
    val c = VesperTheme.colors
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clip(shape)
                .background(if (selected) c.surface else c.onGradient.copy(alpha = 0.18f))
                .border(1.dp, c.onGradient.copy(alpha = 0.35f), shape)
                .testTag(WIZARD_RANGE_CUSTOM_TAG)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            stringResource(R.string.block_wizard_range_custom_link),
            style = VesperTheme.type.label.copy(fontSize = 15.sp),
            color = if (selected) c.ink else c.onGradient,
        )
    }
}

private const val MIN_RANGE_SIZE = 30f

private const val RANGE_SHRINK = 0.94f

@Composable
private fun SchedulePickerHeader(range: TimeRange) {
    val c = VesperTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            stringResource(R.string.block_wizard_blocked_from),
            style = VesperTheme.type.label.copy(fontSize = 15.sp),
            color = c.onGradient,
        )
        // 58 sp on one line; on a narrow screen or a large font scale it shrinks until the range fits.
        var size by remember { mutableFloatStateOf(58f) }
        Text(
            LocalContext.current.formatTimeRange(range),
            style =
                VesperTheme.type.body.copy(
                    fontSize = size.sp,
                    fontWeight = FontWeight.ExtraLight,
                    lineHeight = size.sp,
                    letterSpacing = (-0.03).em,
                ),
            color = c.onGradient,
            // Once at the smallest size the range wraps onto a second line rather than clipping the end time.
            maxLines = if (size > MIN_RANGE_SIZE) 1 else 2,
            softWrap = size <= MIN_RANGE_SIZE,
            onTextLayout = { if (it.hasVisualOverflow && size > MIN_RANGE_SIZE) size *= RANGE_SHRINK },
            modifier = Modifier.testTag(WIZARD_RANGE_TEXT_TAG),
        )
    }
}

@Composable
private fun PresetCard(
    preset: SchedulePreset,
    selected: Boolean,
    onPick: (SchedulePreset) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = VesperTheme.colors
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier =
            modifier
                .heightIn(min = 60.dp)
                .clip(shape)
                .background(if (selected) c.surface else c.onGradient.copy(alpha = 0.18f))
                .border(1.dp, c.onGradient.copy(alpha = 0.35f), shape)
                .testTag(wizardPresetTag(preset))
                .selectable(selected = selected, role = Role.RadioButton, onClick = { onPick(preset) })
                .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        val color = if (selected) c.ink else c.onGradient
        Text(
            stringResource(preset.nameRes()),
            style = VesperTheme.type.label.copy(fontSize = 15.sp),
            color = color,
        )
        Text(
            LocalContext.current.formatTimeRange(preset.range),
            style = VesperTheme.type.body.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
            color = color,
        )
    }
}

private fun SchedulePreset.nameRes(): Int =
    when (this) {
        SchedulePreset.Work -> R.string.block_wizard_range_work
        SchedulePreset.School -> R.string.block_wizard_range_school
        SchedulePreset.Night -> R.string.block_wizard_range_night
        SchedulePreset.Dinner -> R.string.block_wizard_range_dinner
    }
