@file:Suppress("MagicNumber", "TooManyFunctions")

package com.dculus.vesper.feature.devices

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dculus.vesper.core.model.Bedtime
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.FamilyLimits
import com.dculus.vesper.core.model.TimeRange
import com.dculus.vesper.core.ui.components.SectionHeader
import com.dculus.vesper.core.ui.components.V5Card
import com.dculus.vesper.core.ui.components.daysLabel
import com.dculus.vesper.core.ui.icons.V5Icons
import com.dculus.vesper.core.ui.text.formatTime
import com.dculus.vesper.core.ui.text.ruleDuration
import com.dculus.vesper.core.ui.theme.VesperTheme

internal const val FAMILY_DAILY_TAG = "family_daily"
internal const val FAMILY_BEDTIME_TAG = "family_bedtime"
internal const val FAMILY_GIVE_TAG = "family_give"
internal const val FAMILY_UPDATE_TAG = "family_update"

/** Which sheet of the section is open. */
internal enum class FamilySheet { Daily, Bedtime, Give }

/** The "Daily limit and bedtime" section of the Remote screen. */
internal fun LazyListScope.familyItems(
    state: FamilyUiState,
    open: (FamilySheet) -> Unit,
) {
    item(key = "family_header") {
        SectionHeader(stringResource(R.string.family_title), stringResource(R.string.family_sub)) {
            if (state.supported && state.limits != null) {
                CompactPill(
                    stringResource(R.string.family_give),
                    onClick = { open(FamilySheet.Give) },
                    modifier = Modifier.testTag(FAMILY_GIVE_TAG),
                    dark = true,
                    height = 40.dp,
                    icon = V5Icons.plus,
                )
            }
        }
    }
    if (!state.supported) {
        item(key = "family_update") {
            FamilyNote(stringResource(R.string.family_update, state.deviceName), FAMILY_UPDATE_TAG)
        }
        return
    }
    val limits = state.limits
    if (limits == null) {
        item(key = "family_loading") { FamilyNote(stringResource(R.string.family_loading)) }
        return
    }
    item(key = "family_daily") { DailyRow(state) { open(FamilySheet.Daily) } }
    item(key = "family_bedtime") { BedtimeRow(limits.bedtime) { open(FamilySheet.Bedtime) } }
    if (state.offline) {
        item(key = "family_offline") { FamilyNote(stringResource(R.string.family_offline, state.deviceName)) }
    }
}

@Composable
private fun DailyRow(
    state: FamilyUiState,
    onClick: () -> Unit,
) {
    val daily = state.limits?.dailyMins
    val res = LocalResources.current
    val detail =
        when {
            daily == null -> {
                stringResource(R.string.family_off)
            }

            state.usedUp -> {
                stringResource(R.string.family_daily_used_up, res.ruleDuration(daily))
            }

            else -> {
                state.leftMins
                    ?.let { stringResource(R.string.family_daily_left, res.ruleDuration(daily), res.ruleDuration(it)) }
                    ?: stringResource(R.string.family_daily_on, res.ruleDuration(daily))
            }
        }
    val bonus =
        state.bonusTodayMins
            .takeIf { daily != null && it > 0 }
            ?.let { stringResource(R.string.family_daily_bonus, res.ruleDuration(it)) }
    FamilyRow(V5Icons.timer, stringResource(R.string.family_daily_title), detail, bonus, FAMILY_DAILY_TAG, onClick)
}

@Composable
private fun BedtimeRow(
    bedtime: Bedtime?,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val detail =
        if (bedtime == null) {
            stringResource(R.string.family_off)
        } else {
            stringResource(
                R.string.family_range,
                context.formatTime(bedtime.range.start),
                context.formatTime(bedtime.range.end),
            )
        }
    FamilyRow(
        V5Icons.lock,
        stringResource(R.string.family_bedtime_title),
        detail,
        bedtime?.let { daysLabel(it.days) },
        FAMILY_BEDTIME_TAG,
        onClick,
    )
}

@Composable
private fun FamilyRow(
    icon: ImageVector,
    title: String,
    detail: String,
    extra: String?,
    tag: String,
    onClick: () -> Unit,
) {
    val c = VesperTheme.colors
    V5Card(Modifier.fillMaxWidth().testTag(tag), radius = 28.dp, padding = 16.dp, onClick = onClick) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = c.ink, modifier = Modifier.size(24.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = VesperTheme.type.label.copy(fontSize = 15.sp), color = c.ink)
                Text(detail, style = VesperTheme.type.body.copy(fontSize = 13.sp), color = c.textSecondary)
                extra?.let {
                    Text(it, style = VesperTheme.type.body.copy(fontSize = 13.sp), color = c.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun FamilyNote(
    text: String,
    tag: String = "",
) {
    V5Card(Modifier.fillMaxWidth().testTag(tag), radius = 28.dp, padding = 16.dp) {
        Text(
            text,
            style = VesperTheme.type.body.copy(fontSize = 13.sp),
            color = VesperTheme.colors.textSecondary,
        )
    }
}

@Preview(widthDp = 360)
@Composable
internal fun FamilyRowsPreview() {
    val limits = FamilyLimits(120, Bedtime(TimeRange.parse("21:00–07:00"), DaysOfWeek.ALL))
    VesperTheme {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            DailyRow(FamilyUiState("Aarav's phone", limits = limits, todayMins = 70, bonusTodayMins = 30)) {}
            BedtimeRow(limits.bedtime) {}
            FamilyNote("Update Vesper Kids on Aarav's phone to use this.")
        }
    }
}
