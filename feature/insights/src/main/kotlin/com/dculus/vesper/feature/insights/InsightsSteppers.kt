package com.dculus.vesper.feature.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.dculus.vesper.core.ui.components.RoundIconButton
import com.dculus.vesper.core.ui.icons.V5Icons
import com.dculus.vesper.core.ui.theme.VesperTheme

/** Previous/next day with the weekday and date between. */
@Composable
internal fun DayStepper(
    state: InsightsUiState,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val pattern = stringResource(R.string.insights_day_date_pattern)
    val title =
        when (val t = dayTitle(state.dayOffset, state.date, locale)) {
            DayTitle.Today -> stringResource(R.string.insights_day_today)
            DayTitle.Yesterday -> stringResource(R.string.insights_day_yesterday)
            is DayTitle.Weekday -> t.name
        }
    Stepper(
        title = title,
        subtitle = dayDateLabel(state.date, pattern, locale),
        previousDescription = stringResource(R.string.insights_previous_day),
        nextDescription = stringResource(R.string.insights_next_day),
        canStepBack = state.canStepBack,
        canStepForward = state.canStepForward,
        onPrevious = onPrevious,
        onNext = onNext,
    )
}

/** Previous/next seven days with their first and last date between. */
@Composable
internal fun WeekStepper(
    state: InsightsUiState,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val pattern = stringResource(R.string.insights_day_date_pattern)
    val title =
        if (state.weekOffset == 0) {
            stringResource(R.string.insights_last_seven_days)
        } else {
            pluralStringResource(R.plurals.insights_weeks_ago, -state.weekOffset, -state.weekOffset)
        }
    Stepper(
        title = title,
        subtitle =
            stringResource(
                R.string.insights_date_range,
                dayDateLabel(state.date.minusDays(WEEK_DAYS - 1L), pattern, locale),
                dayDateLabel(state.date, pattern, locale),
            ),
        previousDescription = stringResource(R.string.insights_previous_week),
        nextDescription = stringResource(R.string.insights_next_week),
        canStepBack = state.canStepBack,
        canStepForward = state.canStepForward,
        onPrevious = onPrevious,
        onNext = onNext,
    )
}

@Composable
private fun Stepper(
    title: String,
    subtitle: String,
    previousDescription: String,
    nextDescription: String,
    canStepBack: Boolean,
    canStepForward: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundIconButton(V5Icons.back, previousDescription, onPrevious, enabled = canStepBack)
        Column(
            Modifier.semantics(mergeDescendants = true) {},
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, style = VesperTheme.type.label, color = VesperTheme.colors.ink)
            Text(subtitle, style = VesperTheme.type.body, color = VesperTheme.colors.textSecondary)
        }
        RoundIconButton(V5Icons.arrow, nextDescription, onNext, enabled = canStepForward)
    }
}

@Preview(widthDp = 390, locale = "en")
@Composable
internal fun DayStepperPreview() {
    VesperTheme { DayStepper(previewInsightsState(InsightsRange.Day), {}, {}) }
}

@Preview(widthDp = 390, locale = "en")
@Composable
internal fun WeekStepperPreview() {
    VesperTheme { WeekStepper(previewInsightsState(InsightsRange.Week), {}, {}) }
}
