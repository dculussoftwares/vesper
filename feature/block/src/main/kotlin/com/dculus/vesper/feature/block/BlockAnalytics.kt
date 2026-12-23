package com.dculus.vesper.feature.block

import com.dculus.vesper.core.analytics.AnalyticsBuckets
import com.dculus.vesper.core.analytics.AnalyticsEvents.Props
import com.dculus.vesper.core.model.Block
import com.dculus.vesper.core.model.BlockTarget

private const val MAX_APPS = 10

/** "self" for this phone, "child" for a linked phone (never the phone's id or name). */
internal fun BlockTarget.analyticsName(): String = if (this is BlockTarget.Device) "child" else "self"

/** What a block event says about the block: its kind and rounded length, never its name. */
internal fun blockProperties(block: Block): Map<String, Any?> =
    mapOf(
        Props.TYPE to block.type,
        Props.TARGET to block.target.analyticsName(),
        Props.STRICTNESS to block.strictness.name.lowercase(),
        Props.APP_COUNT to block.apps.size,
        Props.APPS to
            block.apps
                .sorted()
                .take(MAX_APPS)
                .joinToString(","),
        Props.CATEGORIES to
            block.categories
                .sorted()
                .joinToString(",") { it.name.lowercase() }
                .ifEmpty { null },
        Props.MINUTES to
            (block.limitMins ?: block.useMins ?: block.durationMins)?.let { AnalyticsBuckets.nearest5(it.toLong()) },
    )
