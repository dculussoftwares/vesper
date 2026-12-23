@file:Suppress("MagicNumber")

package com.dculus.vesper.feature.insights

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dculus.vesper.core.model.formatMinutes
import com.dculus.vesper.core.ui.charts.SmoothAreaChart
import com.dculus.vesper.core.ui.charts.UsageRow
import com.dculus.vesper.core.ui.components.AppIconTile
import com.dculus.vesper.core.ui.components.GlowCard
import com.dculus.vesper.core.ui.components.LoadingSpinner
import com.dculus.vesper.core.ui.components.LocalTabBarPadding
import com.dculus.vesper.core.ui.components.Numeral
import com.dculus.vesper.core.ui.components.SectionHeader
import com.dculus.vesper.core.ui.components.SegmentedPill
import com.dculus.vesper.core.ui.components.SegmentedPillSize
import com.dculus.vesper.core.ui.components.V5Card
import com.dculus.vesper.core.ui.icons.V5Icons
import com.dculus.vesper.core.ui.theme.V5Gradients
import com.dculus.vesper.core.ui.theme.V5Screen
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.dculus.vesper.core.ui.theme.v5StatusBarPadding
import java.util.Date

@Composable
internal fun InsightsRoute(viewModel: InsightsViewModel = hiltViewModel()) {
    val state = viewModel.state.collectAsStateWithLifecycle().value
    val notifications = rememberNotificationAccess { viewModel.setWeeklyNotification(true) }
    InsightsScreen(
        state = state,
        notificationsBlocked = notifications.blocked && (state.weeklyNotification || notifications.refused),
        onEvent = { event ->
            when (event) {
                is InsightsEvent.SelectRange -> {
                    viewModel.selectRange(event.range)
                }

                InsightsEvent.PreviousDay -> {
                    viewModel.previousDay()
                }

                InsightsEvent.NextDay -> {
                    viewModel.nextDay()
                }

                InsightsEvent.PreviousWeek -> {
                    viewModel.previousWeek()
                }

                InsightsEvent.NextWeek -> {
                    viewModel.nextWeek()
                }

                is InsightsEvent.SetWeeklyNotification -> {
                    if (event.on) notifications.enable() else viewModel.setWeeklyNotification(false)
                }

                InsightsEvent.OpenNotificationSettings -> {
                    notifications.openSettings()
                }

                is InsightsEvent.SelectMetric -> {
                    viewModel.selectMetric(event.metric)
                }
            }
        },
    )
}

private val Ranges = InsightsRange.entries
private val Metrics = InsightsMetric.entries

@Composable
internal fun InsightsScreen(
    state: InsightsUiState,
    onEvent: (InsightsEvent) -> Unit,
    modifier: Modifier = Modifier,
    notificationsBlocked: Boolean = false,
) {
    V5Screen(darkContent = false, modifier = modifier) {
        Column(
            Modifier
                .fillMaxSize()
                .v5StatusBarPadding(12.dp)
                .verticalScroll(rememberScrollState())
                .padding(start = 14.dp, end = 14.dp, bottom = 24.dp + LocalTabBarPadding.current),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Header(state.range) { onEvent(InsightsEvent.SelectRange(it)) }
            if (state.range == InsightsRange.Day) {
                DayStepper(state, { onEvent(InsightsEvent.PreviousDay) }, { onEvent(InsightsEvent.NextDay) })
            } else {
                WeekStepper(state, { onEvent(InsightsEvent.PreviousWeek) }, { onEvent(InsightsEvent.NextWeek) })
            }
            val day = state.day
            when {
                state.loading -> {
                    LoadingSpinner()
                }

                day == null -> {
                    EmptyDay(state.range)
                }

                else -> {
                    HeroCard(day, isToday = state.dayOffset == 0, isCurrentWeek = state.weekOffset == 0)
                }
            }
            val week = state.week
            if (!state.loading && state.range == InsightsRange.Week && week != null) {
                WeeklyCard(
                    week = week,
                    current = state.weekOffset == 0,
                    notificationOn = state.weeklyNotification,
                    notificationsBlocked = notificationsBlocked,
                    onNotification = { onEvent(InsightsEvent.SetWeeklyNotification(it)) },
                    onOpenSettings = { onEvent(InsightsEvent.OpenNotificationSettings) },
                )
            }
            if (!state.loading) {
                SectionHeader(
                    stringResource(R.string.insights_activity_title),
                    stringResource(R.string.insights_activity_sub),
                )
                Tiles(state.unlocksToday, state.blockedToday)
            }
            if (day != null) {
                SectionHeader(
                    stringResource(R.string.insights_apps_title),
                    stringResource(
                        if (state.metric ==
                            InsightsMetric.Opens
                        ) {
                            R.string.insights_apps_sub_opens
                        } else {
                            R.string.insights_apps_sub
                        },
                    ),
                )
                AppList(day, state.metric) { onEvent(InsightsEvent.SelectMetric(it)) }
            }
        }
    }
}

@Composable
private fun Header(
    range: InsightsRange,
    onSelect: (InsightsRange) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.insights_title),
            style = VesperTheme.type.title,
            color = VesperTheme.colors.ink,
            modifier = Modifier.semantics { heading() },
        )
        SegmentedPill(
            options = listOf(stringResource(R.string.insights_range_day), stringResource(R.string.insights_range_week)),
            selectedIndex = Ranges.indexOf(range),
            onSelect = { onSelect(Ranges[it]) },
            modifier = Modifier.width(150.dp),
            size = SegmentedPillSize.Small,
        )
    }
}

@Composable
private fun HeroCard(
    day: InsightsDay,
    isToday: Boolean,
    isCurrentWeek: Boolean,
) {
    val colors = VesperTheme.colors
    val label =
        when {
            day.range == InsightsRange.Week && isCurrentWeek -> stringResource(R.string.insights_label_week)
            day.range == InsightsRange.Week -> stringResource(R.string.insights_label_past_week)
            isToday -> stringResource(R.string.insights_label_today)
            else -> stringResource(R.string.insights_metric_screen_time)
        }
    val (hours, minutes) = dayHeroParts(day.heroMins)
    val unit = VesperTheme.type.rule.copy(fontSize = 22.sp, fontWeight = FontWeight.Light)
    val unitColor = colors.onGradient.copy(alpha = 0.8f)
    val averageLabel =
        if (day.range == InsightsRange.Day) {
            stringResource(R.string.insights_avg_per_hour, Math.round(day.average))
        } else {
            formatMinutes(Math.round(day.average))
        }
    val heroDescription = stringResource(R.string.insights_hero_description, label, formatMinutes(day.heroMins))
    GlowCard(V5Gradients.brand, Modifier.fillMaxWidth(), radius = 34.dp) {
        Column(
            Modifier.clearAndSetSemantics { contentDescription = heroDescription },
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label,
                    style = VesperTheme.type.label.copy(fontSize = 15.sp),
                    color = colors.onGradient,
                    modifier = Modifier.weight(1f),
                )
                AverageChip(stringResource(R.string.insights_avg_chip, averageLabel))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    hours,
                    style = VesperTheme.type.displayL,
                    color = colors.onGradient,
                    modifier = Modifier.alignByBaseline(),
                )
                Text(
                    stringResource(R.string.insights_unit_hours),
                    style = unit,
                    color = unitColor,
                    modifier = Modifier.alignByBaseline(),
                )
                Text(
                    minutes,
                    style = VesperTheme.type.displayL,
                    color = colors.onGradient,
                    modifier = Modifier.padding(start = 6.dp).alignByBaseline(),
                )
                Text(
                    stringResource(R.string.insights_unit_minutes),
                    style = unit,
                    color = unitColor,
                    modifier = Modifier.alignByBaseline(),
                )
            }
        }
        Column(Modifier.padding(top = 14.dp)) {
            val axis =
                day.axisLabels.ifEmpty {
                    listOf(
                        stringResource(R.string.insights_axis_12am),
                        stringResource(R.string.insights_axis_6am),
                        stringResource(R.string.insights_axis_12pm),
                        stringResource(R.string.insights_axis_6pm),
                        stringResource(R.string.insights_axis_11pm),
                    )
                }
            val chartDescription =
                stringResource(
                    when {
                        day.range == InsightsRange.Day -> R.string.insights_chart_day
                        isCurrentWeek -> R.string.insights_chart_week
                        else -> R.string.insights_chart_past_week
                    },
                    averageLabel,
                )
            SmoothAreaChart(
                values = day.values,
                max = day.chartMax,
                axisLabels = axis,
                contentDescription = chartDescription,
                highlightIndex = day.highlightIndex,
            )
        }
    }
}

/** "Avg 6m/h": white at 22 %, 26 dp tall, 12 sp bold. */
@Composable
private fun AverageChip(text: String) {
    val white = VesperTheme.colors.onGradient
    Box(
        Modifier
            .height(26.dp)
            .background(white.copy(alpha = 0.22f), RoundedCornerShape(13.dp))
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = VesperTheme.type.tag, color = white)
    }
}

@Composable
private fun Tiles(
    unlocks: Int,
    blocked: Int,
) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CountTile(
            title = stringResource(R.string.insights_unlocks),
            count = unlocks,
            caption = stringResource(R.string.insights_today),
            description = stringResource(R.string.insights_unlocks_description, unlocks),
            gradient = V5Gradients.brand,
            fontSize = 54.sp,
            modifier = Modifier.weight(1f),
        )
        CountTile(
            title = stringResource(R.string.insights_blocked),
            count = blocked,
            caption = stringResource(R.string.insights_times_today),
            description = stringResource(R.string.insights_blocked_description, blocked),
            gradient = V5Gradients.brand,
            fontSize = 45.sp,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun CountTile(
    title: String,
    count: Int,
    caption: String,
    description: String,
    gradient: com.dculus.vesper.core.ui.theme.V5Gradient,
    fontSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier,
) {
    val white = VesperTheme.colors.onGradient
    GlowCard(
        gradient,
        modifier.fillMaxHeight().clearAndSetSemantics { contentDescription = description },
        radius = 32.dp,
        padding = 16.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Text(title, style = VesperTheme.type.label.copy(fontSize = 15.sp), color = white)
            Numeral(count.toString(), description, fontSize, white)
            Text(caption, style = VesperTheme.type.label.copy(fontSize = 13.sp), color = white)
        }
    }
}

@Composable
private fun AppList(
    day: InsightsDay,
    metric: InsightsMetric,
    onMetric: (InsightsMetric) -> Unit,
) {
    V5Card(Modifier.fillMaxWidth(), radius = 34.dp, padding = 0.dp) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            SegmentedPill(
                options =
                    listOf(
                        stringResource(R.string.insights_metric_screen_time),
                        stringResource(R.string.insights_metric_opens),
                    ),
                selectedIndex = Metrics.indexOf(metric),
                onSelect = { onMetric(Metrics[it]) },
                modifier = Modifier.padding(vertical = 6.dp),
                size = SegmentedPillSize.Small,
            )
            if (day.apps.isEmpty()) {
                Text(
                    stringResource(R.string.insights_no_apps),
                    style = VesperTheme.type.body,
                    color = VesperTheme.colors.textSecondary,
                    modifier = Modifier.padding(vertical = 10.dp),
                )
            }
            day.apps.forEach { app ->
                UsageRow(
                    icon = { AppIconTile(app.pkg, 38.dp, label = app.label) },
                    name = app.label,
                    timeText =
                        if (metric == InsightsMetric.ScreenTime) {
                            formatMinutes(app.value)
                        } else {
                            pluralStringResource(R.plurals.insights_opens_count, app.value, app.value)
                        },
                    fraction = app.fraction,
                    recentFraction = recentShare(app, metric, day.range),
                    subtitle =
                        if (metric == InsightsMetric.ScreenTime && day.range == InsightsRange.Day) {
                            lastUsedText(app)
                        } else {
                            null
                        },
                )
            }
        }
    }
}

/** "Last used 2:14 PM · 8 min": when the app was last in the foreground and how long that stretch lasted. */
@Composable
private fun lastUsedText(app: RankedApp): String? {
    if (app.lastUsedMillis <= 0) return null
    val context = LocalContext.current
    val time = remember(app.lastUsedMillis) { DateFormat.getTimeFormat(context).format(Date(app.lastUsedMillis)) }
    val session = formatMinutes(sessionMinutes(app.lastSessionMillis))
    return stringResource(R.string.insights_last_used, time, session)
}

@Composable
private fun EmptyDay(range: InsightsRange) {
    val isDay = range == InsightsRange.Day
    V5Card(Modifier.fillMaxWidth(), radius = 34.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(if (isDay) R.string.insights_empty_title else R.string.insights_empty_week_title),
                style = VesperTheme.type.bodyL,
                color = VesperTheme.colors.ink,
            )
            Text(
                stringResource(if (isDay) R.string.insights_empty_body else R.string.insights_empty_week_body),
                style = VesperTheme.type.body,
                color = VesperTheme.colors.textSecondary,
            )
        }
    }
}

@Preview(widthDp = 390, heightDp = 844, locale = "en")
@Composable
internal fun InsightsPreview() {
    InsightsScreen(previewInsightsState(InsightsRange.Day), {})
}

@Preview(widthDp = 390, heightDp = 844, locale = "en")
@Composable
internal fun InsightsWeekPreview() {
    InsightsScreen(previewInsightsState(InsightsRange.Week), {})
}
