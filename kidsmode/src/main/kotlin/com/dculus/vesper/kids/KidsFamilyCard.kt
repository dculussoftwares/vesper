@file:Suppress("MagicNumber")

package com.dculus.vesper.kids

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dculus.vesper.core.model.AppBonus
import com.dculus.vesper.core.model.Bedtime
import com.dculus.vesper.core.model.DayBonus
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.FamilyLimits
import com.dculus.vesper.core.model.FamilyRules
import com.dculus.vesper.core.model.TimeRange
import com.dculus.vesper.core.model.format12h
import com.dculus.vesper.core.ui.components.V5Card
import com.dculus.vesper.core.ui.components.daysLabel
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.dculus.vesper.kidsmode.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal const val KIDS_HOME_FAMILY_TAG = "kids_home_family"

/** Whether there is anything of the parent's daily limit, bedtime or bonus time to tell the child. */
internal val FamilyRules.hasAnything: Boolean
    get() = !limits.isEmpty || bonuses.isNotEmpty() || appBonuses.isNotEmpty()

/**
 * What the parent set for the whole phone, said openly: the daily limit with the time left, bedtime, and the extra
 * time received. [family] holds only today's and still running bonuses.
 */
@Composable
internal fun KidsFamilyCard(
    parent: String,
    family: FamilyRules,
    todayMins: Int?,
    modifier: Modifier = Modifier,
) {
    V5Card(modifier.fillMaxWidth().testTag(KIDS_HOME_FAMILY_TAG), padding = 16.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(VesperTheme.spacing.gap12)) {
            val bonus = family.bonuses.sumOf { it.mins }
            family.limits.dailyMins?.let { daily ->
                val left = todayMins?.let { (daily + bonus - it).coerceAtLeast(0) }
                FamilyLine(
                    title = stringResource(R.string.kids_family_daily, duration(daily)),
                    detail =
                        when (left) {
                            null -> null
                            0 -> stringResource(R.string.kids_family_used_up)
                            else -> stringResource(R.string.kids_family_left, duration(left))
                        },
                )
            }
            family.limits.bedtime?.let {
                FamilyLine(
                    title =
                        stringResource(
                            R.string.kids_family_bedtime,
                            it.range.start.format12h(),
                            it.range.end.format12h(),
                        ),
                    detail = daysLabel(it.days),
                )
            }
            if (bonus > 0) {
                FamilyLine(title = pluralStringResource(R.plurals.kids_family_bonus, bonus, parent, bonus))
            }
            val context = LocalContext.current
            family.appBonuses.forEach {
                FamilyLine(
                    title =
                        pluralStringResource(
                            R.plurals.kids_family_app_bonus,
                            it.mins,
                            parent,
                            it.mins,
                            appLabel(context, it.pkg),
                        ),
                    detail =
                        stringResource(
                            R.string.kids_family_app_bonus_until,
                            it.until
                                .atZone(ZoneId.systemDefault())
                                .toLocalTime()
                                .format12h(),
                        ),
                )
            }
        }
    }
}

@Composable
private fun FamilyLine(
    title: String,
    detail: String? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(VesperTheme.spacing.gap4)) {
        Text(title, style = VesperTheme.type.cardTitle, color = VesperTheme.colors.ink)
        detail?.let { Text(it, style = VesperTheme.type.body, color = VesperTheme.colors.textSecondary) }
    }
}

@Preview(widthDp = 360)
@Composable
internal fun KidsFamilyCardPreview() {
    VesperTheme {
        KidsFamilyCard(
            parent = "Asha",
            family =
                FamilyRules(
                    FamilyLimits(120, Bedtime(TimeRange.parse("21:00–07:00"), DaysOfWeek.ALL)),
                    listOf(DayBonus(LocalDate.of(2026, 1, 5), 30)),
                    listOf(AppBonus("com.example.game", 15, Instant.EPOCH)),
                ),
            todayMins = 72,
            modifier = Modifier.padding(16.dp),
        )
    }
}
