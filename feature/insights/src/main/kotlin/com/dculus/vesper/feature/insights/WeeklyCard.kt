@file:Suppress("MagicNumber")

package com.dculus.vesper.feature.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.PillButtonSize
import com.dculus.vesper.core.ui.components.V5Card
import com.dculus.vesper.core.ui.components.V5Toggle
import com.dculus.vesper.core.ui.text.usageDuration
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.dculus.vesper.core.usage.MIN_DAYS_TO_COMPARE
import com.dculus.vesper.core.usage.WeekApp
import com.dculus.vesper.core.usage.WeekComparison
import com.dculus.vesper.core.usage.WeeklyReport
import java.time.format.TextStyle
import kotlin.math.abs

/**
 * The week's report: one sentence against the week before, the goal, the top apps and, for the current week, the
 * switch for the Monday notification.
 */
@Composable
internal fun WeeklyCard(
    week: WeekSummary,
    current: Boolean,
    notificationOn: Boolean,
    notificationsBlocked: Boolean,
    onNotification: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val report = week.report
    V5Card(modifier.fillMaxWidth(), radius = 34.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Summary(report, current)
            if (report.daysWithData > 0) {
                Facts(report, current)
                TopApps(report.topApps, week.appLabels)
            }
            if (current) {
                NotificationSwitch(notificationOn, notificationsBlocked, onNotification, onOpenSettings)
            }
        }
    }
}

@Composable
private fun Summary(
    report: WeeklyReport,
    current: Boolean,
) {
    Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val title =
            stringResource(if (current) R.string.insights_week_card_title else R.string.insights_week_card_title_past)
        val res = LocalResources.current
        val locale = LocalConfiguration.current.locales[0]
        val pattern = stringResource(R.string.insights_short_date_pattern)
        val dates =
            stringResource(
                R.string.insights_date_range,
                shortDate(report.start, pattern, locale),
                shortDate(report.end, pattern, locale),
            )
        Secondary(stringResource(R.string.insights_week_card_heading, title, dates))
        Text(sentence(report.comparison, current), style = VesperTheme.type.cardTitle, color = VesperTheme.colors.ink)
        val average = report.avgMins
        val previous = report.previousAvgMins
        if (report.comparison == null) {
            Secondary(
                pluralStringResource(
                    R.plurals.insights_week_not_enough_body,
                    MIN_DAYS_TO_COMPARE,
                    MIN_DAYS_TO_COMPARE,
                ),
            )
            if (average != null) {
                Secondary(stringResource(R.string.insights_week_average, res.usageDuration(average)))
            }
        } else if (average != null && previous != null) {
            Secondary(
                stringResource(
                    R.string.insights_week_averages,
                    res.usageDuration(average),
                    res.usageDuration(previous),
                ),
            )
        }
    }
}

@Composable
private fun sentence(
    comparison: WeekComparison?,
    current: Boolean,
): String {
    val res = LocalResources.current
    return when (comparison) {
        null -> {
            stringResource(R.string.insights_week_not_enough)
        }

        is WeekComparison.Less -> {
            stringResource(
                if (current) R.string.insights_week_less else R.string.insights_week_less_past,
                res.usageDuration(comparison.mins),
            )
        }

        is WeekComparison.More -> {
            stringResource(
                if (current) R.string.insights_week_more else R.string.insights_week_more_past,
                res.usageDuration(comparison.mins),
            )
        }

        WeekComparison.Same -> {
            stringResource(if (current) R.string.insights_week_same else R.string.insights_week_same_past)
        }
    }
}

@Composable
private fun Facts(
    report: WeeklyReport,
    current: Boolean,
) {
    val res = LocalResources.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // The streak is about now; an earlier week only says how many of its days were under the goal.
        if (current && report.streak > 0) {
            Fact(pluralStringResource(R.plurals.insights_week_streak, report.streak, report.streak))
        }
        Fact(
            pluralStringResource(
                R.plurals.insights_week_under_goal,
                report.daysWithData,
                report.daysUnderGoal,
                report.daysWithData,
            ),
        )
        report.bestDay?.let {
            val weekday = it.date.dayOfWeek.getDisplayName(TextStyle.FULL, LocalConfiguration.current.locales[0])
            Fact(stringResource(R.string.insights_week_best_day, weekday, res.usageDuration(it.mins)))
        }
        Fact(pluralStringResource(R.plurals.insights_week_blocks, report.blocksFired, report.blocksFired))
        Secondary(
            stringResource(
                if (current) R.string.insights_week_goal else R.string.insights_week_goal_past,
                res.usageDuration(report.goalMins),
            ),
        )
    }
}

@Composable
private fun TopApps(
    apps: List<WeekApp>,
    labels: Map<String, String>,
) {
    val res = LocalResources.current
    if (apps.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Secondary(stringResource(R.string.insights_week_top_apps))
        apps.forEach { app ->
            Row(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Fact(labels[app.pkg] ?: app.pkg)
                    app.changeMins?.let { Secondary(changeText(it)) }
                }
                Fact(res.usageDuration(app.avgMins))
            }
        }
    }
}

@Composable
private fun changeText(change: Int): String {
    val res = LocalResources.current
    return when {
        change == 0 -> stringResource(R.string.insights_week_app_same)
        change < 0 -> stringResource(R.string.insights_week_app_less, res.usageDuration(abs(change)))
        else -> stringResource(R.string.insights_week_app_more, res.usageDuration(change))
    }
}

@Composable
private fun NotificationSwitch(
    on: Boolean,
    blocked: Boolean,
    onChange: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Fact(stringResource(R.string.insights_weekly_switch))
                Secondary(stringResource(R.string.insights_weekly_switch_sub))
            }
            V5Toggle(checked = on, onCheckedChange = null)
        }
        if (blocked) {
            Secondary(stringResource(R.string.insights_weekly_blocked))
            PillButton(
                stringResource(R.string.insights_weekly_open_settings),
                onOpenSettings,
                size = PillButtonSize.Compact,
            )
        }
    }
}

@Composable
private fun Fact(text: String) {
    Text(text, style = VesperTheme.type.bodyL, color = VesperTheme.colors.ink)
}

@Composable
private fun Secondary(text: String) {
    Text(text, style = VesperTheme.type.body, color = VesperTheme.colors.textSecondary)
}

@Preview(widthDp = 390, locale = "en")
@Composable
internal fun WeeklyCardPreview() {
    VesperTheme { WeeklyCard(previewWeekSummary(), true, true, true, {}, {}) }
}

@Preview(widthDp = 390, locale = "en")
@Composable
internal fun WeeklyCardNotEnoughPreview() {
    VesperTheme { WeeklyCard(previewWeekSummary(comparable = false), true, false, false, {}, {}) }
}
