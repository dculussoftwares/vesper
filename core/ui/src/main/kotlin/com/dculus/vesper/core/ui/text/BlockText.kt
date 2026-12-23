package com.dculus.vesper.core.ui.text

import android.content.Context
import android.content.res.Resources
import com.dculus.vesper.core.model.BlockSentence
import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.model.LimitPeriod
import com.dculus.vesper.core.model.SummaryApps
import com.dculus.vesper.core.model.generatedBlockName
import com.dculus.vesper.core.ui.R

/**
 * A block's name in the viewer's language. The stored name is the English one [generatedBlockName] gave it (by this
 * app or by the parent's); a name that is not one of those is shown as it is.
 */
fun Resources.blockDisplayName(storedName: String): String {
    val type = BlockType.entries.firstOrNull { generatedBlockName(it) == storedName } ?: return storedName
    return getString(
        when (type) {
            BlockType.LIMIT -> R.string.sf_block_name_limit
            BlockType.CYCLE -> R.string.sf_block_name_cycle
            BlockType.SCHEDULE -> R.string.sf_block_name_schedule
            BlockType.NOW -> R.string.sf_block_name_now
            BlockType.PAUSE -> R.string.sf_block_name_pause
        },
    )
}

private fun Resources.summaryApps(apps: SummaryApps): String {
    val shown = apps.shown
    return when {
        shown.isEmpty() -> getString(R.string.sf_summary_apps_these)
        shown.size == 1 -> shown[0]
        apps.more == 0 -> getString(R.string.sf_summary_apps_two, shown[0], shown[1])
        else -> getQuantityString(R.plurals.sf_summary_apps_more, apps.more, shown[0], shown[1], apps.more)
    }
}

/** The plural that picks a sentence's verb form. "These apps", with no app chosen yet, is more than one. */
private val SummaryApps.quantity: Int get() = if (shown.isEmpty()) 2 else shown.size + more

/**
 * The summary card of the wizard's last step. [categoryText] ("Social apps") stands for the apps when the block covers
 * categories.
 */
fun Context.blockSentence(
    sentence: BlockSentence,
    categoryText: String? = null,
): String {
    val res = resources
    val apps = categoryText ?: res.summaryApps(sentence.apps)
    val count = if (categoryText == null) sentence.apps.quantity else 2
    return when (sentence) {
        is BlockSentence.Limit -> {
            res.getQuantityString(
                if (sentence.period == LimitPeriod.HOURLY) {
                    R.plurals.sf_summary_limit_hourly
                } else {
                    R.plurals.sf_summary_limit_daily
                },
                count,
                apps,
                res.ruleDuration(sentence.mins),
                res.daysInSentence(sentence.days),
            )
        }

        is BlockSentence.Cycle -> {
            res.getQuantityString(
                R.plurals.sf_summary_cycle,
                count,
                apps,
                sentence.useMins,
                res.ruleDuration(sentence.restMins),
                res.daysInSentence(sentence.days),
            )
        }

        is BlockSentence.Schedule -> {
            res.getQuantityString(
                R.plurals.sf_summary_schedule,
                count,
                apps,
                formatTime(sentence.range.start),
                formatTime(sentence.range.end),
                res.daysInSentence(sentence.days),
            )
        }

        is BlockSentence.Now -> {
            res.getQuantityString(R.plurals.sf_summary_now, count, apps, res.ruleDuration(sentence.mins))
        }

        is BlockSentence.Pause -> {
            res.getQuantityString(
                R.plurals.sf_summary_pause,
                count,
                apps,
                sentence.secs,
                res.daysInSentence(sentence.days),
            )
        }
    }
}
