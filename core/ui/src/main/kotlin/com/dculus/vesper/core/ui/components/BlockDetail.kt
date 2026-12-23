package com.dculus.vesper.core.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.dculus.vesper.core.model.Block
import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.model.DEFAULT_PAUSE_SECONDS
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.LimitPeriod
import com.dculus.vesper.core.model.daysText
import com.dculus.vesper.core.ui.R
import com.dculus.vesper.core.ui.text.commaList
import com.dculus.vesper.core.ui.text.daysTitle
import com.dculus.vesper.core.ui.text.formatTimeRange
import com.dculus.vesper.core.ui.text.shortDuration
import com.dculus.vesper.core.ui.text.spacedDuration

/** The grey line under a block's name, e.g. "10m on, 30m off · Instagram, YouTube" (prototype `desc`). */
@Composable
fun blockDetail(
    b: Block,
    appLabels: List<String>,
): String {
    val context = LocalContext.current
    val res = LocalResources.current
    val apps =
        when {
            b.categories.isNotEmpty() -> categoryAppsText(b.categories, (b.apps - b.categoryApps).size)
            appLabels.isEmpty() -> stringResource(R.string.sf_block_detail_apps_none)
            appLabels.size <= 2 -> res.commaList(appLabels)
            else -> pluralStringResource(R.plurals.sf_block_detail_apps_many, appLabels.size, appLabels.size)
        }
    return when (b.type) {
        BlockType.CYCLE -> {
            stringResource(
                R.string.sf_block_detail_cycle,
                res.shortDuration(b.useMins ?: 0),
                res.shortDuration(b.restMins ?: 0),
                apps,
            )
        }

        BlockType.LIMIT -> {
            stringResource(
                if (b.period == LimitPeriod.HOURLY) {
                    R.string.sf_block_detail_limit_hourly
                } else {
                    R.string.sf_block_detail_limit_daily
                },
                res.spacedDuration(b.limitMins ?: 0),
                apps,
            )
        }

        BlockType.SCHEDULE -> {
            stringResource(
                R.string.sf_block_detail_schedule,
                daysLabel(b.days),
                b.range?.let { context.formatTimeRange(it) }.orEmpty(),
                apps,
            )
        }

        BlockType.NOW -> {
            stringResource(R.string.sf_block_detail_now, res.spacedDuration(b.durationMins ?: 0), apps)
        }

        BlockType.PAUSE -> {
            stringResource(R.string.sf_block_detail_pause, b.pauseSecs ?: DEFAULT_PAUSE_SECONDS, apps)
        }
    }
}

/** "Every day", "Mon–Fri", "Sat–Sun", "No days" or the short day names. */
@Composable
fun daysLabel(days: DaysOfWeek): String = LocalResources.current.daysTitle(daysText(days))
