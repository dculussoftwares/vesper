package com.dculus.vesper.core.testing

import com.dculus.vesper.core.analytics.Analytics
import com.dculus.vesper.core.analytics.NoAnalytics
import com.dculus.vesper.core.blocking.engine.AppUsageProvider
import com.dculus.vesper.core.blocking.engine.BootCounter
import com.dculus.vesper.core.blocking.engine.CycleStateStore
import com.dculus.vesper.core.blocking.engine.MonotonicClock
import com.dculus.vesper.core.blocking.evaluator.AppUsageSnapshot
import com.dculus.vesper.core.blocking.evaluator.CycleKey
import com.dculus.vesper.core.blocking.evaluator.CycleState
import com.dculus.vesper.core.blocking.strict.StrictGate
import com.dculus.vesper.core.data.repository.BreakRepository
import com.dculus.vesper.core.data.repository.EmergencyUnlockRepository
import java.time.Clock
import java.time.Instant
import java.time.ZonedDateTime

/** Today's foreground time per package, set by the test. */
class FakeAppUsageProvider(
    val usedMs: MutableMap<String, Long> = mutableMapOf(),
) : AppUsageProvider {
    override suspend fun usage(
        pkgs: Set<String>,
        now: ZonedDateTime,
    ): Map<String, AppUsageSnapshot> = pkgs.associateWith { AppUsageSnapshot(usedMs[it] ?: 0, usedMs[it] ?: 0) }

    override suspend fun totalTodayMs(now: ZonedDateTime): Long = usedMs.values.sum()
}

class FakeCycleStateStore(
    val states: MutableMap<CycleKey, CycleState> = mutableMapOf(),
) : CycleStateStore {
    override suspend fun load(key: CycleKey): CycleState? = states[key]

    override suspend fun save(
        key: CycleKey,
        state: CycleState,
        now: Instant,
    ) {
        states[key] = state
    }
}

/** A real [StrictGate] over fakes. It asks nothing unless a block or break is strict. */
@Suppress("LongParameterList")
fun testStrictGate(
    breaks: BreakRepository = FakeBreakRepository(),
    clock: Clock = TestClock(),
    usage: AppUsageProvider = FakeAppUsageProvider(),
    cycles: CycleStateStore = FakeCycleStateStore(),
    emergencies: EmergencyUnlockRepository = FakeEmergencyUnlockRepository(),
    monotonic: MonotonicClock = MonotonicClock { clock.millis() },
    boots: BootCounter = BootCounter { 1 },
    analytics: Analytics = NoAnalytics,
): StrictGate = StrictGate(usage, cycles, breaks, emergencies, clock, monotonic, boots, analytics)
