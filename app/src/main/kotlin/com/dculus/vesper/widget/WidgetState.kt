package com.dculus.vesper.widget

import com.dculus.vesper.core.blocking.evaluator.AppUsageSnapshot
import com.dculus.vesper.core.model.AppCategory
import com.dculus.vesper.core.model.Block
import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.model.BreakSession
import com.dculus.vesper.core.model.LimitPeriod
import com.dculus.vesper.core.model.fallbackAppLabel
import java.time.Instant
import java.time.ZonedDateTime

/** How many limit blocks the widget lists. */
internal const val WIDGET_LIMIT_ROWS = 3

private const val MILLIS_PER_MINUTE = 60_000L

internal data class ScreenTimeUi(
    val totalMins: Int,
    val goalMins: Int,
)

/**
 * One time-limit block: [appLabel] and [moreApps] name it, [leftMins] is 0 once it is used up. A block with
 * [categories] is named by those instead, and [moreApps] counts the apps chosen besides them.
 */
internal data class LimitRowUi(
    val blockId: String,
    val appLabel: String,
    val moreApps: Int,
    val leftMins: Int,
    val categories: Set<AppCategory> = emptySet(),
)

internal data class WidgetState(
    /** When the running break ends; null when no break runs. */
    val breakEndsAt: Instant?,
    /** Null without usage access: then nothing measured can be shown, the limits included. */
    val screenTime: ScreenTimeUi?,
    /** Today's limits, the closest to running out first, at most [WIDGET_LIMIT_ROWS]. */
    val limits: List<LimitRowUi>,
)

/** What [widgetState] is built from. */
internal class WidgetInputs(
    val now: ZonedDateTime,
    val screenTime: ScreenTimeUi?,
    val blocks: List<Block>,
    /** Foreground time per app of [blocks]' limits, today and in this clock hour. */
    val usage: Map<String, AppUsageSnapshot>,
    val appLabels: Map<String, String>,
    val breakSession: BreakSession?,
)

/** When the break ends, or null when none runs (an elapsed break stays stored until someone ends it). */
internal fun runningBreakEnd(
    session: BreakSession?,
    now: Instant,
): Instant? = session?.endsAt?.takeIf { it > now }

/** The limit blocks that count today. */
internal fun limitsToday(
    blocks: List<Block>,
    now: ZonedDateTime,
): List<Block> =
    blocks.filter {
        it.type == BlockType.LIMIT && it.enabled && it.limitMins != null && it.period != null &&
            (it.allApps.isNotEmpty() || it.categories.isNotEmpty()) && now.dayOfWeek in it.days
    }

/** Pure: what the widget shows. */
internal fun widgetState(inputs: WidgetInputs): WidgetState =
    WidgetState(
        breakEndsAt = runningBreakEnd(inputs.breakSession, inputs.now.toInstant()),
        screenTime = inputs.screenTime,
        limits = if (inputs.screenTime == null) emptyList() else limitRows(inputs),
    )

private fun limitRows(inputs: WidgetInputs): List<LimitRowUi> =
    limitsToday(inputs.blocks, inputs.now)
        .map { block ->
            val labels =
                if (block.categories.isEmpty()) {
                    block.apps.map { inputs.appLabels[it] ?: fallbackAppLabel(it) }.sortedBy { it.lowercase() }
                } else {
                    emptyList()
                }
            val usedMs =
                block.allApps.sumOf { pkg ->
                    val used = inputs.usage[pkg]
                    when (block.period) {
                        LimitPeriod.HOURLY -> used?.thisHourMs
                        else -> used?.todayMs
                    } ?: 0L
                }
            val leftMs = ((block.limitMins ?: 0) * MILLIS_PER_MINUTE - usedMs).coerceAtLeast(0L)
            leftMs to
                LimitRowUi(
                    blockId = block.id,
                    appLabel = labels.firstOrNull().orEmpty(),
                    moreApps =
                        if (block.categories.isEmpty()) labels.size - 1 else (block.apps - block.categoryApps).size,
                    categories = block.categories,
                    // Rounded up: "0 min left" is only ever shown as "Used up".
                    leftMins = ((leftMs + MILLIS_PER_MINUTE - 1) / MILLIS_PER_MINUTE).toInt(),
                )
        }.sortedWith(compareBy<Pair<Long, LimitRowUi>> { it.first }.thenBy { it.second.appLabel.lowercase() })
        .take(WIDGET_LIMIT_ROWS)
        .map { it.second }
