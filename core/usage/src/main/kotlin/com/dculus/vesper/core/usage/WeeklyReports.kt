package com.dculus.vesper.core.usage

import com.dculus.vesper.core.data.db.BlockEventDao
import com.dculus.vesper.core.data.db.UsageDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** [WeeklyReport]s built from the history stored on the phone. */
interface WeeklyReports {
    /** The report of the week [weeksBack] weeks before [today] (see [reportWeekEnd]), live. */
    fun observe(
        today: LocalDate,
        weeksBack: Int,
        goalMins: Int,
    ): Flow<WeeklyReport>
}

class RoomWeeklyReports
    @Inject
    constructor(
        private val usage: UsageDao,
        private val blockEvents: BlockEventDao,
    ) : WeeklyReports {
        /** Overridable in tests, like the usage repository's. */
        internal var zoneProvider: () -> ZoneId = { ZoneId.systemDefault() }

        override fun observe(
            today: LocalDate,
            weeksBack: Int,
            goalMins: Int,
        ): Flow<WeeklyReport> {
            val end = reportWeekEnd(today, weeksBack)
            val start = end.minusDays(REPORT_WEEK_DAYS - 1L)
            val zone = zoneProvider()
            return combine(
                // All of the history, not just two weeks: the streak may reach further back.
                usage.observeTotals(today.minusDays(UsageRepository.HISTORY_DAYS.toLong()), end),
                usage.observeDays(start.minusDays(REPORT_WEEK_DAYS.toLong()), end),
                blockEvents.observeCountBetween(
                    start.atStartOfDay(zone).toInstant(),
                    end.plusDays(1).atStartOfDay(zone).toInstant(),
                ),
            ) { totals, apps, blocked ->
                weeklyReport(
                    end = end,
                    history = totals.map { DayTotals(it.date, it.totalMs, it.opens, it.unlocks) },
                    apps = apps.map { AppDayUsage(it.date, it.pkg, it.foregroundMs) },
                    blocksFired = blocked,
                    goalMins = goalMins,
                )
            }
        }
    }
