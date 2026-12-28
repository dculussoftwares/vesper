package com.dculus.vesper.kids.monitoring

import android.content.Context
import androidx.core.content.edit
import com.dculus.vesper.core.data.db.BlockEventDao
import com.dculus.vesper.core.usage.UsageRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

private const val KEY_PRUNED_ON = "pruned_on"

/**
 * Once a day, drops block events older than [UsageRepository.HISTORY_DAYS] complete days. The phone app does this in
 * its usage backfill, which a child's phone never runs.
 */
class BlockEventPruner
    @Inject
    constructor(
        @ApplicationContext context: Context,
        private val blockEvents: BlockEventDao,
        private val clock: Clock,
    ) {
        private val prefs = context.getSharedPreferences("block_event_pruning", Context.MODE_PRIVATE)

        suspend fun pruneIfDue() {
            val today = LocalDate.now(clock)
            if (prefs.getLong(KEY_PRUNED_ON, Long.MIN_VALUE) == today.toEpochDay()) return
            val oldest = today.minusDays(UsageRepository.HISTORY_DAYS.toLong())
            blockEvents.deleteBefore(oldest.atStartOfDay(clock.zone).toInstant())
            // Written after the delete, so a failed one is tried again at the next check.
            prefs.edit { putLong(KEY_PRUNED_ON, today.toEpochDay()) }
        }
    }
