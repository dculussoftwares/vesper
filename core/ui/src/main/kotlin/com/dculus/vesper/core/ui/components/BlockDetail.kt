package com.dculus.vesper.core.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.dculus.vesper.core.model.Block
import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.model.DEFAULT_PAUSE_SECONDS
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.LimitPeriod
import com.dculus.vesper.core.model.dialLabel
import com.dculus.vesper.core.model.durationLabel
import com.dculus.vesper.core.ui.R
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/** The grey line under a block's name, e.g. "10m on, 30m off · Instagram, YouTube" (prototype `desc`). */
@Composable
fun blockDetail(
    b: Block,
    appLabels: List<String>,
): String {
    val apps =
        when {
            b.categories.isNotEmpty() -> categoryAppsText(b.categories, (b.apps - b.categoryApps).size)
            appLabels.isEmpty() -> stringResource(R.string.sf_block_detail_apps_none)
            appLabels.size <= 2 -> appLabels.joinToString(", ")
            else -> stringResource(R.string.sf_block_detail_apps_many, appLabels.size)
        }
    return when (b.type) {
        BlockType.CYCLE -> {
            stringResource(R.string.sf_block_detail_cycle, dialLabel(b.useMins ?: 0), dialLabel(b.restMins ?: 0), apps)
        }

        BlockType.LIMIT -> {
            stringResource(
                if (b.period ==
                    LimitPeriod.HOURLY
                ) {
                    R.string.sf_block_detail_limit_hourly
                } else {
                    R.string.sf_block_detail_limit_daily
                },
                durationLabel(b.limitMins ?: 0),
                apps,
            )
        }

        BlockType.SCHEDULE -> {
            stringResource(R.string.sf_block_detail_schedule, daysLabel(b.days), b.range?.format12h().orEmpty(), apps)
        }

        BlockType.NOW -> {
            stringResource(R.string.sf_block_detail_now, durationLabel(b.durationMins ?: 0), apps)
        }

        BlockType.PAUSE -> {
            stringResource(R.string.sf_block_detail_pause, b.pauseSecs ?: DEFAULT_PAUSE_SECONDS, apps)
        }
    }
}

/** "Every day", "Mon–Fri", "Sat–Sun", "No days" or the short day names. */
@Composable
fun daysLabel(days: DaysOfWeek): String =
    when {
        days == DaysOfWeek.ALL -> {
            stringResource(R.string.sf_block_days_every_day)
        }

        days == DaysOfWeek.WEEKDAYS -> {
            stringResource(R.string.sf_block_days_weekdays)
        }

        days == DaysOfWeek.WEEKENDS -> {
            stringResource(R.string.sf_block_days_weekends)
        }

        days.isEmpty -> {
            stringResource(R.string.sf_block_days_none)
        }

        else -> {
            DayOfWeek.entries
                .filter {
                    it in days
                }.joinToString(", ") { it.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }
        }
    }
