package com.dculus.vesper.feature.insights

import com.dculus.vesper.core.usage.WeeklyReport
import com.dculus.vesper.core.usage.WeeklyReports
import com.dculus.vesper.core.usage.reportWeekEnd
import com.dculus.vesper.core.usage.weeklyReport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import java.time.LocalDate

internal class FakeReports(
    var build: (LocalDate, Int, Int) -> WeeklyReport = { today, weeksBack, goal ->
        weeklyReport(reportWeekEnd(today, weeksBack), emptyList(), emptyList(), 0, goal)
    },
) : WeeklyReports {
    /** The weeksBack of every report asked for. */
    val requested = mutableListOf<Int>()

    override fun observe(
        today: LocalDate,
        weeksBack: Int,
        goalMins: Int,
    ): Flow<WeeklyReport> {
        requested += weeksBack
        return flowOf(build(today, weeksBack, goalMins))
    }
}

internal class FakeStore(
    on: Boolean = false,
) : WeeklySummaryStore {
    override val enabled = MutableStateFlow(on)
    var posted: LocalDate? = null

    override suspend fun setEnabled(enabled: Boolean) {
        this.enabled.value = enabled
    }

    override suspend fun lastPosted(): LocalDate? = posted

    override suspend fun setLastPosted(date: LocalDate) {
        posted = date
    }
}

internal class FakeScheduler : WeeklySummaryScheduler {
    var scheduled = 0
    var booked = 0
    var cancelled = 0

    override fun schedule() {
        scheduled++
    }

    override fun scheduleNext() {
        booked++
    }

    override fun cancel() {
        cancelled++
    }
}
