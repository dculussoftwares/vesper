@file:Suppress("MagicNumber", "TooManyFunctions")

package com.dculus.vesper.feature.devices

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dculus.vesper.core.model.BONUS_MINUTES_OPTIONS
import com.dculus.vesper.core.model.Bedtime
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.MAX_DAILY_LIMIT_MINS
import com.dculus.vesper.core.model.MIN_DAILY_LIMIT_MINS
import com.dculus.vesper.core.model.RulerScale
import com.dculus.vesper.core.model.TimeRange
import com.dculus.vesper.core.model.v5BigValue
import com.dculus.vesper.core.sync.DeviceApp
import com.dculus.vesper.core.ui.components.DayChips
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.PillButtonSize
import com.dculus.vesper.core.ui.components.PillButtonVariant
import com.dculus.vesper.core.ui.components.TickRuler
import com.dculus.vesper.core.ui.components.TickRulerColors
import com.dculus.vesper.core.ui.components.V5BottomSheet
import com.dculus.vesper.core.ui.text.bigValueUnit
import com.dculus.vesper.core.ui.text.formatTime
import com.dculus.vesper.core.ui.text.ruleDuration
import com.dculus.vesper.core.ui.theme.VesperTheme
import java.time.DayOfWeek

internal const val FAMILY_SAVE_TAG = "family_save"
internal const val FAMILY_TURN_OFF_TAG = "family_turn_off"
internal const val FAMILY_TIME_TAG = "family_bedtime_times"

internal fun familyGiveTag(mins: Int) = "family_give_$mins"

internal fun familyTargetTag(pkg: String?) = "family_target_${pkg ?: "daily"}"

private val DAILY_SCALE = RulerScale(min = MIN_DAILY_LIMIT_MINS, max = MAX_DAILY_LIMIT_MINS, step = 15)
private const val DEFAULT_DAILY_MINS = 120
private val DEFAULT_BEDTIME = Bedtime(TimeRange.parse("21:00–07:00"), DaysOfWeek.ALL)

/** What the section can ask for. */
internal data class FamilyActions(
    val onDailyLimit: (Int?) -> Unit = {},
    val onBedtime: (Bedtime?) -> Unit = {},
    val onGiveTime: (mins: Int, app: DeviceApp?) -> Unit = { _, _ -> },
)

/** The sheets of the section; [open] is the one showing. */
@Composable
internal fun FamilySheets(
    state: FamilyUiState,
    open: FamilySheet?,
    actions: FamilyActions,
    onClose: () -> Unit,
) {
    V5BottomSheet(visible = open == FamilySheet.Daily, onDismiss = onClose) {
        DailyLimitSheet(
            current = state.limits?.dailyMins,
            onSave = {
                onClose()
                actions.onDailyLimit(it)
            },
        )
    }
    V5BottomSheet(visible = open == FamilySheet.Bedtime, onDismiss = onClose) {
        BedtimeSheet(
            current = state.limits?.bedtime,
            onSave = {
                onClose()
                actions.onBedtime(it)
            },
        )
    }
    V5BottomSheet(visible = open == FamilySheet.Give, onDismiss = onClose) {
        GiveTimeSheet(
            hasDailyLimit = state.limits?.dailyMins != null,
            apps = state.apps,
            onGive = { mins, app ->
                onClose()
                actions.onGiveTime(mins, app)
            },
        )
    }
}

/** Sets or turns off the daily limit: 30 min to 12 h in steps of 15. */
@Composable
internal fun DailyLimitSheet(
    current: Int?,
    onSave: (Int?) -> Unit,
) {
    val c = VesperTheme.colors
    val type = VesperTheme.type
    var mins by rememberSaveable(current) { mutableIntStateOf(current ?: DEFAULT_DAILY_MINS) }
    val big = v5BigValue(mins)
    val length = LocalResources.current.ruleDuration(mins)
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(stringResource(R.string.family_daily_title), style = type.heading, color = c.ink)
        Text(stringResource(R.string.family_daily_body), style = type.body, color = c.textSecondary)
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier.clearAndSetSemantics { contentDescription = length },
        ) {
            Text(big.value, style = type.displayXL.copy(fontSize = 88.sp), color = c.ink)
            Text(
                LocalResources.current.bigValueUnit(big),
                style = type.rule.copy(fontSize = 24.sp),
                color = c.textSecondary,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        TickRuler(
            value = mins,
            onValueChange = { mins = it },
            scale = DAILY_SCALE,
            colors = TickRulerColors.breakSheet(),
            contentDescription = stringResource(R.string.family_daily_ruler),
            valueDescription = length,
        )
        SaveAndTurnOff(isOn = current != null, onSave = { onSave(mins) }, onTurnOff = { onSave(null) })
    }
}

/** Sets or turns off bedtime: a nightly window and the days it starts on. */
@Composable
internal fun BedtimeSheet(
    current: Bedtime?,
    onSave: (Bedtime?) -> Unit,
) {
    val c = VesperTheme.colors
    val type = VesperTheme.type
    var range by remember(current) { mutableStateOf((current ?: DEFAULT_BEDTIME).range) }
    var days by remember(current) { mutableStateOf((current ?: DEFAULT_BEDTIME).days) }
    var picking by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(stringResource(R.string.family_bedtime_title), style = type.heading, color = c.ink)
        Text(stringResource(R.string.family_bedtime_body), style = type.body, color = c.textSecondary)
        PillButton(
            text =
                stringResource(
                    R.string.family_range,
                    LocalContext.current.formatTime(range.start),
                    LocalContext.current.formatTime(range.end),
                ),
            onClick = { picking = true },
            variant = PillButtonVariant.Secondary,
            modifier = Modifier.fillMaxWidth().testTag(FAMILY_TIME_TAG),
        )
        DayChips(
            selected = DayOfWeek.entries.filterTo(hashSetOf()) { it in days },
            onSelectedChange = { days = DaysOfWeek.of(*it.toTypedArray()) },
        )
        SaveAndTurnOff(
            isOn = current != null,
            onSave = { onSave(Bedtime(range, days)) },
            onTurnOff = { onSave(null) },
        )
    }
    if (picking) {
        BedtimePickerDialog(
            initial = range,
            onDismiss = { picking = false },
            onConfirm = {
                range = it
                picking = false
            },
        )
    }
}

@Composable
private fun SaveAndTurnOff(
    isOn: Boolean,
    onSave: () -> Unit,
    onTurnOff: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PillButton(
            text = stringResource(R.string.family_save),
            onClick = onSave,
            variant = PillButtonVariant.Primary,
            modifier = Modifier.fillMaxWidth().testTag(FAMILY_SAVE_TAG),
        )
        if (isOn) {
            PillButton(
                text = stringResource(R.string.family_turn_off),
                onClick = onTurnOff,
                variant = PillButtonVariant.Text,
                size = PillButtonSize.Medium,
                modifier = Modifier.fillMaxWidth().testTag(FAMILY_TURN_OFF_TAG),
            )
        }
    }
}

/** Extra time without a request: on today's daily limit (when there is one) or on one app. */
@Composable
internal fun GiveTimeSheet(
    hasDailyLimit: Boolean,
    apps: List<DeviceApp>,
    onGive: (mins: Int, app: DeviceApp?) -> Unit,
) {
    val c = VesperTheme.colors
    val type = VesperTheme.type
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val app = apps.firstOrNull { it.pkg == chosen }
    // Without a daily limit there is nothing to add to: an app has to be picked.
    val canGive = app != null || (chosen == null && hasDailyLimit)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.family_give), style = type.heading, color = c.ink)
        Text(stringResource(R.string.family_give_body), style = type.body, color = c.textSecondary)
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 260.dp)) {
            if (hasDailyLimit) {
                item { Choice(stringResource(R.string.family_give_daily), chosen == null, null) { chosen = null } }
            }
            items(apps, key = { it.pkg }) { Choice(it.label, chosen == it.pkg, it.pkg) { chosen = it.pkg } }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BONUS_MINUTES_OPTIONS.forEach { mins ->
                PillButton(
                    text = stringResource(R.string.family_give_option, mins),
                    onClick = { onGive(mins, app) },
                    size = PillButtonSize.Sheet,
                    enabled = canGive,
                    modifier = Modifier.weight(1f).testTag(familyGiveTag(mins)),
                )
            }
        }
    }
}

@Composable
private fun Choice(
    label: String,
    selected: Boolean,
    pkg: String?,
    onSelect: () -> Unit,
) {
    val c = VesperTheme.colors
    Text(
        label,
        style = VesperTheme.type.label.copy(fontSize = 15.sp),
        color = if (selected) c.onGradient else c.ink,
        modifier =
            Modifier
                .fillMaxWidth()
                .background(if (selected) c.ink else c.surfaceRaised, VesperTheme.shapes.card)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .testTag(familyTargetTag(pkg)),
    )
}

@Preview(widthDp = 360)
@Composable
internal fun DailyLimitSheetPreview() {
    VesperTheme {
        Column(Modifier.background(VesperTheme.colors.surfaceRaised).padding(18.dp)) {
            DailyLimitSheet(current = 120, onSave = {})
        }
    }
}

@Preview(widthDp = 360)
@Composable
internal fun BedtimeSheetPreview() {
    VesperTheme {
        Column(Modifier.background(VesperTheme.colors.surfaceRaised).padding(18.dp)) {
            BedtimeSheet(current = DEFAULT_BEDTIME, onSave = {})
        }
    }
}

@Preview(widthDp = 360)
@Composable
internal fun GiveTimeSheetPreview() {
    VesperTheme {
        Column(Modifier.background(VesperTheme.colors.surfaceRaised).padding(18.dp)) {
            GiveTimeSheet(hasDailyLimit = true, apps = listOf(DeviceApp("a.yt", "YouTube")), onGive = { _, _ -> })
        }
    }
}
