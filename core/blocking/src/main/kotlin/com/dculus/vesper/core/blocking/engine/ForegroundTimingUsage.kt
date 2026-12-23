package com.dculus.vesper.core.blocking.engine

import com.dculus.vesper.core.blocking.evaluator.AppUsageSnapshot
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What the engine itself measured since the process started. It is the [AppUsageProvider] only while usage access
 * is missing; otherwise [UsageStatsAppUsageProvider] adds its [LiveForegroundSource] delta to the UsageStats aggregate.
 */
@Singleton
class ForegroundTimingUsage
    @Inject
    constructor() :
    AppUsageProvider,
        ForegroundTimeRecorder,
        LiveForegroundSource {
        private class Interval(
            val pkg: String,
            val from: Instant,
            var to: Instant,
        )

        private val lock = Any()
        private val intervals = ArrayList<Interval>()

        override fun record(
            pkg: String,
            from: Instant,
            to: Instant,
        ) {
            if (!to.isAfter(from)) return
            synchronized(lock) {
                // Nothing reads further back than the current day (about 25 h with a DST change).
                val oldest = to.minus(RETENTION)
                intervals.removeAll { it.to < oldest }
                val last = intervals.lastOrNull()
                if (last != null && last.pkg == pkg && last.to == from) {
                    last.to = to
                } else {
                    intervals += Interval(pkg, from, to)
                }
            }
        }

        override suspend fun usage(
            pkgs: Set<String>,
            now: ZonedDateTime,
        ): Map<String, AppUsageSnapshot> {
            val dayStart = now.toLocalDate().atStartOfDay(now.zone).toInstant()
            val hourStart = now.truncatedTo(ChronoUnit.HOURS).toInstant()
            val end = now.toInstant()
            synchronized(lock) {
                intervals.removeAll { it.to <= dayStart }
                return pkgs.associateWith { pkg ->
                    val own = intervals.filter { it.pkg == pkg }
                    AppUsageSnapshot(
                        todayMs = own.sumOf { overlapMs(it, dayStart, end) },
                        thisHourMs = own.sumOf { overlapMs(it, hourStart, end) },
                    )
                }
            }
        }

        /** Everything measured today, with no exclusions: [UsageStatsAppUsageProvider] applies them. */
        override suspend fun totalTodayMs(now: ZonedDateTime): Long =
            foregroundByPackage(
                now.toLocalDate().atStartOfDay(now.zone).toInstant(),
                now.toInstant(),
            ).values.sum()

        override fun foregroundByPackage(
            from: Instant,
            to: Instant,
        ): Map<String, Long> =
            synchronized(lock) {
                intervals
                    .groupBy { it.pkg }
                    .mapValues { (_, own) -> own.sumOf { overlapMs(it, from, to) } }
                    .filterValues { it > 0 }
            }

        override fun foregroundMs(
            pkg: String,
            from: Instant,
            to: Instant,
        ): Long =
            synchronized(lock) {
                intervals.filter { it.pkg == pkg }.sumOf { overlapMs(it, from, to) }
            }

        private companion object {
            val RETENTION: Duration = Duration.ofHours(36)
        }

        private fun overlapMs(
            i: Interval,
            from: Instant,
            to: Instant,
        ): Long {
            val start = maxOf(i.from, from)
            val stop = minOf(i.to, to)
            return if (stop > start) stop.toEpochMilli() - start.toEpochMilli() else 0L
        }
    }
