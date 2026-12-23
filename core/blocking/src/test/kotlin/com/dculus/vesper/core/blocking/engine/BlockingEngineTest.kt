package com.dculus.vesper.core.blocking.engine

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.telecom.TelecomManager
import com.dculus.vesper.core.blocking.ForegroundAppTracker
import com.dculus.vesper.core.blocking.ForegroundEnvironment
import com.dculus.vesper.core.blocking.evaluator.BlockReason
import com.dculus.vesper.core.blocking.evaluator.CycleKey
import com.dculus.vesper.core.blocking.evaluator.CycleState
import com.dculus.vesper.core.blocking.evaluator.Decision
import com.dculus.vesper.core.blocking.screen.BlockPresenter
import com.dculus.vesper.core.data.repository.CategoryApps
import com.dculus.vesper.core.model.AppCategory
import com.dculus.vesper.core.model.Bedtime
import com.dculus.vesper.core.model.Block
import com.dculus.vesper.core.model.BlockSource
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.model.CYCLE_TOTAL_PKG
import com.dculus.vesper.core.model.CycleScope
import com.dculus.vesper.core.model.DayBonus
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.FamilyLimits
import com.dculus.vesper.core.model.FamilyRules
import com.dculus.vesper.core.model.LimitPeriod
import com.dculus.vesper.core.model.TimeRange
import com.dculus.vesper.core.testing.FakeBlockRepository
import com.dculus.vesper.core.testing.FakeBreakRepository
import com.dculus.vesper.core.testing.FakeCategoryApps
import com.dculus.vesper.core.testing.FakeLockedAppsRepository
import com.dculus.vesper.core.testing.FakeSettingsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Optional
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val APP = "com.social"
private const val OTHER = "com.news"
private const val LAUNCHER = "com.launcher"
private const val DIALER = "com.dialer"

/** Tuesday 2023-11-14 09:59:00Z. */
private val START: Instant = Instant.parse("2023-11-14T09:59:00Z")

private class FakeEnv : ForegroundEnvironment {
    override val ownPackage = "com.dculus.vesper"

    override fun imePackages(): Set<String> = emptySet()

    override fun isActivity(
        packageName: String,
        className: String,
    ): Boolean = true

    override fun nowMillis(): Long = 0L
}

private class RecordingPresenter : BlockPresenter {
    val shown = mutableListOf<Pair<String, Decision.Block>>()
    var dismissals = 0
    var showing = true

    data class Timer(
        val pkg: String,
        val remainingMs: Long,
        val totalMs: Long,
        val expanded: Boolean,
    )

    val timers = mutableListOf<Timer>()
    var timerHides = 0

    override fun showAppTimer(
        pkg: String,
        remainingMs: Long,
        totalMs: Long,
        expanded: Boolean,
    ) {
        timers += Timer(pkg, remainingMs, totalMs, expanded)
    }

    override fun hideAppTimer() {
        timerHides++
    }

    override fun isShowing(): Boolean = showing

    override fun show(
        pkg: String,
        decision: Decision.Block,
    ) {
        shown += pkg to decision
    }

    override fun dismissOverlay() {
        dismissals++
    }
}

private class MemoryCycleStore : CycleStateStore {
    val states = HashMap<CycleKey, CycleState>()
    var failSaves = false

    override suspend fun load(key: CycleKey): CycleState? = states[key]

    override suspend fun save(
        key: CycleKey,
        state: CycleState,
        now: Instant,
    ) {
        check(!failSaves) { "cycle store unavailable" }
        states[key] = state
    }
}

/** Wall clock that follows the test scheduler's virtual time, so timers and `Instant.now` agree. */
@OptIn(ExperimentalCoroutinesApi::class)
private class VirtualClock(
    private val scope: TestScope,
) : Clock() {
    var currentZone: ZoneId = ZoneOffset.UTC

    override fun getZone(): ZoneId = currentZone

    override fun withZone(zone: ZoneId): Clock = this

    /** Simulates the user setting the wall clock forward without the scheduler's time moving. */
    var jumpMs = 0L

    override fun instant(): Instant = START.plusMillis(scope.testScheduler.currentTime + jumpMs)
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@Suppress("LargeClass")
class BlockingEngineTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private class Rig(
        val scope: TestScope,
        context: Context,
        val cycles: MemoryCycleStore = MemoryCycleStore(),
    ) {
        val clock = VirtualClock(scope)
        val tracker = ForegroundAppTracker(FakeEnv())
        val categories = FakeCategoryApps()
        val blocks = FakeBlockRepository(categories)
        val locked = FakeLockedAppsRepository(clock)
        val breaks = FakeBreakRepository(clock)
        val settings = FakeSettingsRepository()
        val presenter = RecordingPresenter()
        val events = mutableListOf<Triple<String, String?, String>>()
        var failEvents = false
        var breakEnds = 0
        val usage = ForegroundTimingUsage()
        val family = MutableStateFlow(FamilyRules())
        val passes = PausePasses { scope.testScheduler.currentTime }
        val engine =
            BlockingEngine(
                tracker,
                blocks,
                locked,
                breaks,
                settings,
                { flowOf(emptyList()) },
                cycles,
                { pkg, blockId, reason, _ ->
                    check(!failEvents) { "event log unavailable" }
                    events += Triple(pkg, blockId, reason)
                },
                usage,
                usage,
                AndroidBlockAllowlistProvider(context),
                presenter,
                { breakEnds++ },
                clock,
                { scope.testScheduler.currentTime },
                StandardTestDispatcher(scope.testScheduler),
                Optional.of(FamilyRulesSource { family }),
                passes,
            )

        fun open(pkg: String) = tracker.onWindowStateChanged(pkg, "$pkg.Main")

        suspend fun pass(ms: Long) {
            scope.advanceTimeBy(ms)
            scope.runCurrent()
        }
    }

    private fun block(
        id: String,
        type: BlockType,
        apps: Set<String> = setOf(APP),
        limitMins: Int? = null,
        period: LimitPeriod? = null,
        useMins: Int? = null,
        restMins: Int? = null,
        range: TimeRange? = null,
        durationMins: Int? = null,
        startedAt: Instant? = null,
    ) = Block(
        id = id,
        target = BlockTarget.ThisPhone,
        type = type,
        name = id,
        apps = apps,
        limitMins = limitMins,
        period = period,
        useMins = useMins,
        restMins = restMins,
        range = range,
        durationMins = durationMins,
        startedAt = startedAt,
        days = DaysOfWeek.ALL,
        enabled = true,
        createdAt = START,
        source = BlockSource.MANUAL,
    )

    private fun rig(
        scope: TestScope,
        launcherPackage: String = LAUNCHER,
        cycles: MemoryCycleStore = MemoryCycleStore(),
    ): Rig {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val info = ResolveInfo().apply { activityInfo = ActivityInfo().apply { packageName = launcherPackage } }
        shadowOf(context.packageManager).addResolveInfoForIntent(home, info)
        return Rig(scope, context, cycles)
    }

    @Test fun nowBlockStartsAndEndsWhileAppStaysOpen() =
        runTest {
            val r = rig(this)
            r.engine.start()
            r.open(APP)
            r.pass(1_000)
            assertTrue(r.presenter.shown.isEmpty(), "no block yet")

            r.blocks.upsert(
                block("now", BlockType.NOW, durationMins = 10, startedAt = r.clock.instant()),
            )
            r.pass(1_000)
            assertEquals(1, r.presenter.shown.size)
            val (pkg, decision) = r.presenter.shown.single()
            assertEquals(APP, pkg)
            assertEquals(BlockReason.NOW, decision.reason)
            assertEquals(listOf(Triple<String, String?, String>(APP, "now", "NOW")), r.events)

            // The block screen's own "home" jump lands on the launcher right away: that must not dismiss it.
            r.open(LAUNCHER)
            r.pass(1_000)
            assertEquals(0, r.presenter.dismissals)

            // Opening the app again inside the block shows it again; after the block it is let through.
            r.open(APP)
            r.pass(1_000)
            assertEquals(2, r.presenter.shown.size)
            r.open(LAUNCHER)
            r.pass(10 * 60_000L)
            r.open(APP)
            r.pass(60_000)
            assertEquals(2, r.presenter.shown.size)
            assertEquals(2, r.events.size)
            r.engine.stop()
        }

    @Test fun aNewlyInstalledGameIsBlockedWithoutAnEdit() =
        runTest {
            val r = rig(this)
            r.blocks.upsert(
                block("games", BlockType.NOW, apps = emptySet(), durationMins = 60, startedAt = r.clock.instant())
                    .copy(categories = setOf(AppCategory.GAMES)),
            )
            r.engine.start()
            r.open(APP)
            r.pass(1_000)
            assertTrue(r.presenter.shown.isEmpty())

            // Installed while it is already in front.
            r.categories.apps.value = CategoryApps(mapOf(AppCategory.GAMES to setOf(APP)))
            r.pass(1_000)
            assertEquals(
                APP,
                r.presenter.shown
                    .single()
                    .first,
            )
            r.engine.stop()
        }

    @Test fun theAppsOfACategoryShareOneLimit() =
        runTest {
            val r = rig(this)
            r.categories.apps.value = CategoryApps(mapOf(AppCategory.SOCIAL to setOf(APP, OTHER)))
            r.blocks.upsert(
                block("limit", BlockType.LIMIT, apps = emptySet(), limitMins = 1, period = LimitPeriod.DAILY)
                    .copy(categories = setOf(AppCategory.SOCIAL)),
            )
            r.engine.start()
            r.open(APP)
            r.pass(40_000)
            r.open(OTHER)
            r.pass(30_000)
            assertEquals(
                OTHER,
                r.presenter.shown
                    .first()
                    .first,
            )
            assertEquals(
                BlockReason.LIMIT_DAILY,
                r.presenter.shown
                    .first()
                    .second.reason,
            )
            r.engine.stop()
        }

    @Test fun pauseShowsWithoutABlockEventAndAPassLetsTheVisitThrough() =
        runTest {
            val r = rig(this)
            r.blocks.upsert(block("pause", BlockType.PAUSE).copy(pauseSecs = 5))
            r.engine.start()
            r.open(APP)
            r.pass(1_000)
            val (pkg, decision) = r.presenter.shown.single()
            assertEquals(APP, pkg)
            assertEquals(Decision.Block(BlockReason.PAUSE, "pause", null, 5), decision)
            assertTrue(r.events.isEmpty(), "a pause is not a block that fired")

            // The pause screen goes home; "Open" grants the pass before the app comes to the front.
            r.open(LAUNCHER)
            r.pass(5_000)
            r.passes.grant(APP)
            r.open(APP)
            r.pass(60_000)
            // A quick reply elsewhere, then back.
            r.open(OTHER)
            r.pass(30_000)
            r.open(APP)
            r.pass(1_000)
            assertEquals(1, r.presenter.shown.size)

            r.open(OTHER)
            r.pass(61_000)
            r.open(APP)
            r.pass(1_000)
            assertEquals(2, r.presenter.shown.size)
            assertTrue(r.events.isEmpty())
            r.engine.stop()
        }

    @Test fun aPassDoesNotLiftARealBlock() =
        runTest {
            val r = rig(this)
            r.blocks.upsert(block("pause", BlockType.PAUSE).copy(pauseSecs = 5))
            r.engine.start()
            r.open(LAUNCHER)
            r.passes.grant(APP)
            r.open(APP)
            r.pass(1_000)
            assertTrue(r.presenter.shown.isEmpty())

            r.blocks.upsert(block("now", BlockType.NOW, durationMins = 10, startedAt = r.clock.instant()))
            r.pass(1_000)
            assertEquals(
                BlockReason.NOW,
                r.presenter.shown
                    .single()
                    .second.reason,
            )
            assertEquals(1, r.events.size)
            r.engine.stop()
        }

    @Test fun scheduleBoundaryWhileAppStaysOpenTriggersBlock() =
        runTest {
            val r = rig(this)
            r.blocks.upsert(
                block("sched", BlockType.SCHEDULE, range = TimeRange(LocalTime.of(10, 0), LocalTime.of(11, 0))),
            )
            r.engine.start()
            r.open(APP)
            r.pass(30_000)
            assertTrue(r.presenter.shown.isEmpty())

            // 09:59:30 -> the timer was re-armed for 10:00:00 and fires without any foreground event.
            r.pass(30_000)
            assertEquals(1, r.presenter.shown.size)
            assertEquals(
                BlockReason.SCHEDULE,
                r.presenter.shown
                    .single()
                    .second.reason,
            )
            r.engine.stop()
        }

    @Test fun dailyLimitBlocksWhileTheAppStaysOpenAndABonusLetsItOnAgain() =
        runTest {
            val r = rig(this)
            r.family.value = FamilyRules(FamilyLimits(dailyMins = 30))
            r.engine.start()
            r.open(OTHER)
            r.pass(20 * 60_000L)
            assertTrue(r.presenter.shown.isEmpty())

            // Time in other apps counts: 10 minutes are left for this one.
            r.open(APP)
            r.pass(10 * 60_000L - 1_000)
            assertTrue(r.presenter.shown.isEmpty())
            r.pass(1_000)
            assertEquals(
                BlockReason.TOTAL_LIMIT,
                r.presenter.shown
                    .single()
                    .second.reason,
            )

            val today =
                r.clock
                    .instant()
                    .atZone(ZoneOffset.UTC)
                    .toLocalDate()
            r.family.value = FamilyRules(FamilyLimits(dailyMins = 30), listOf(DayBonus(today, 15)))
            r.scope.runCurrent()
            assertTrue(r.engine.decide(APP, r.clock.instant()) == Decision.Allow)
            r.engine.stop()
        }

    @Test fun bedtimeAloneKeepsTheEngineActive() =
        runTest {
            val r = rig(this)
            r.engine.start()
            r.scope.runCurrent()
            assertTrue(!r.engine.hasActiveRules.value)
            r.family.value =
                FamilyRules(
                    FamilyLimits(
                        bedtime = Bedtime(TimeRange(LocalTime.of(10, 0), LocalTime.of(11, 0)), DaysOfWeek.ALL),
                    ),
                )
            r.open(APP)
            r.pass(30_000)
            assertTrue(r.engine.hasActiveRules.value)
            assertTrue(r.presenter.shown.isEmpty())
            r.pass(30_000)
            assertEquals(
                BlockReason.BEDTIME,
                r.presenter.shown
                    .single()
                    .second.reason,
            )
            r.engine.stop()
        }

    @Test fun clockChangeReevaluatesScheduleImmediately() =
        runTest {
            val r = rig(this)
            r.blocks.upsert(
                block("sched", BlockType.SCHEDULE, range = TimeRange(LocalTime.of(10, 0), LocalTime.of(11, 0))),
            )
            r.engine.start()
            r.open(APP)
            r.pass(1_000)
            assertTrue(r.presenter.shown.isEmpty())

            // The wall clock is set past 10:00 while the timer for 10:00 is still pending.
            r.clock.jumpMs = 5 * 60_000L
            r.engine.onClockChanged()
            r.scope.runCurrent()
            assertEquals(1, r.presenter.shown.size)
            r.engine.stop()
        }

    @Test fun clockJumpIsNotBookedAsForegroundTime() =
        runTest {
            val r = rig(this)
            r.blocks.upsert(block("cycle", BlockType.CYCLE, useMins = 1, restMins = 5))
            r.engine.start()
            r.open(APP)
            r.pass(1_000)
            r.clock.jumpMs = 10 * 60_000L
            r.engine.onClockChanged()
            r.scope.runCurrent()
            assertTrue(r.presenter.shown.isEmpty(), "a clock jump must not use up the cycle")
            r.engine.stop()
        }

    @Test fun breakEndIsAnnouncedAfterClockJumpPastIt() =
        runTest {
            val r = rig(this)
            r.breaks.start(5)
            r.engine.start()
            r.pass(1_000)
            assertEquals(0, r.breakEnds)
            r.clock.jumpMs = 10 * 60_000L
            r.engine.onClockChanged()
            r.scope.runCurrent()
            assertEquals(1, r.breakEnds)
            r.engine.stop()
        }

    @Test fun timeZoneChangeKeepsBookedForegroundTime() =
        runTest {
            val r = rig(this)
            r.blocks.upsert(block("cycle", BlockType.CYCLE, useMins = 1, restMins = 5))
            r.engine.start()
            r.open(APP)
            r.pass(20_000)
            r.clock.currentZone = ZoneOffset.ofHours(2)
            r.engine.onClockChanged()
            r.pass(1_000)
            assertEquals(
                20_000L,
                r.cycles.states[CycleKey("cycle", APP)]?.usedMs,
                "the 20 s before the zone change count",
            )
            r.engine.stop()
        }

    @Test fun smallClockCorrectionIsNotChargedAsUse() =
        runTest {
            val r = rig(this)
            r.blocks.upsert(block("cycle", BlockType.CYCLE, useMins = 1, restMins = 5))
            r.engine.start()
            r.open(APP)
            r.pass(20_000)
            r.clock.jumpMs = 40_000L
            r.engine.onClockChanged()
            r.pass(1_000)
            assertTrue(r.presenter.shown.isEmpty())
            assertEquals(20_000L, r.cycles.states[CycleKey("cycle", APP)]?.usedMs)
            r.engine.stop()
        }

    @Test fun clockRolledBackDoesNotRepeatBreakEnd() =
        runTest {
            val r = rig(this)
            r.breaks.start(5)
            r.engine.start()
            r.pass(5 * 60_000L + 1_000)
            assertEquals(1, r.breakEnds)
            r.clock.jumpMs = -10 * 60_000L
            r.engine.onClockChanged()
            r.pass(1_000)
            assertEquals(1, r.breakEnds)
            r.engine.stop()
        }

    @Test fun newBreakAfterRollbackIsStillAnnounced() =
        runTest {
            val r = rig(this)
            r.breaks.start(5)
            r.engine.start()
            r.pass(5 * 60_000L + 1_000)
            assertEquals(1, r.breakEnds)
            // Clock rolled back, then a new break replaces the finished one: it is a different session, announce it.
            r.clock.jumpMs = -(5 * 60_000L + 1_000)
            r.engine.onClockChanged()
            r.pass(1_000)
            r.breaks.end()
            r.breaks.start(5)
            r.pass(5 * 60_000L + 1_000)
            assertEquals(2, r.breakEnds)
            r.engine.stop()
        }

    @Test fun timeZoneChangeReevaluatesScheduleImmediately() =
        runTest {
            val r = rig(this)
            r.blocks.upsert(
                block("sched", BlockType.SCHEDULE, range = TimeRange(LocalTime.of(10, 0), LocalTime.of(11, 0))),
            )
            r.engine.start()
            r.open(APP)
            r.pass(1_000)
            assertTrue(r.presenter.shown.isEmpty())

            // Same instant (09:59 UTC), but the device is now at UTC+1 where it is 10:59 and the schedule runs.
            r.clock.currentZone = ZoneOffset.ofHours(1)
            r.engine.onClockChanged()
            r.scope.runCurrent()
            assertEquals(1, r.presenter.shown.size)
            r.engine.stop()
        }

    @Test fun timerIsRearmedAfterEachEvaluation() =
        runTest {
            val r = rig(this)
            // Two separate windows: a block that ends at 10:00 and one that starts at 10:30.
            r.blocks.upsert(
                block("a", BlockType.SCHEDULE, range = TimeRange(LocalTime.of(9, 0), LocalTime.of(10, 0))),
            )
            r.blocks.upsert(
                block("b", BlockType.SCHEDULE, range = TimeRange(LocalTime.of(10, 30), LocalTime.of(11, 0))),
            )
            r.engine.start()
            r.open(APP)
            r.pass(1_000)
            assertEquals(1, r.presenter.shown.size) // 09:59 is inside "a"
            r.open(LAUNCHER)
            r.pass(1_000)
            r.pass(2 * 60_000L)
            r.open(APP) // about 10:01: allowed again; the timer must now wait for 10:30
            r.pass(1_000)
            assertEquals(1, r.presenter.shown.size)
            r.pass(28 * 60_000L)
            assertEquals(1, r.presenter.shown.size)
            r.pass(2 * 60_000L)
            assertEquals(2, r.presenter.shown.size)
            assertEquals(
                "b",
                r.presenter.shown
                    .last()
                    .second.blockId,
            )
            r.engine.stop()
        }

    @Test fun cycleBlockCountsForegroundTimeAndPersistsIt() =
        runTest {
            val r = rig(this)
            r.blocks.upsert(block("cycle", BlockType.CYCLE, useMins = 1, restMins = 5))
            r.engine.start()
            r.open(APP)
            r.pass(30_000)
            assertTrue(r.presenter.shown.isEmpty())
            assertEquals(30_000L, r.cycles.states[CycleKey("cycle", APP)]?.usedMs)

            r.pass(30_000)
            assertEquals(1, r.presenter.shown.size)
            assertEquals(
                BlockReason.CYCLE_REST,
                r.presenter.shown
                    .single()
                    .second.reason,
            )
            val state = r.cycles.states.getValue(CycleKey("cycle", APP))
            assertEquals(r.clock.instant().plusSeconds(5 * 60), state.lockedUntil)
            r.engine.stop()
        }

    @Test fun editingTheCycleRuleStartsFromAFreshState() =
        runTest {
            val r = rig(this)
            r.blocks.upsert(block("cycle", BlockType.CYCLE, useMins = 1, restMins = 5))
            r.engine.start()
            r.open(APP)
            r.pass(30_000)
            assertEquals(30_000L, r.cycles.states[CycleKey("cycle", APP)]?.usedMs)

            // The database drops the stored state of a block whose rule changed; the engine must not resurrect it.
            r.blocks.upsert(block("cycle", BlockType.CYCLE, useMins = 1, restMins = 10))
            r.cycles.states.clear()
            r.pass(20_000)
            r.engine.stop()
            val used = r.cycles.states[CycleKey("cycle", APP)]?.usedMs ?: 0L
            assertTrue(used <= 20_000L, "the old 30 s must not come back, was $used")
        }

    @Test fun cycleWindowsAreIndependentPerApp() =
        runTest {
            val r = rig(this)
            r.blocks.upsert(block("cycle", BlockType.CYCLE, apps = setOf(APP, OTHER), useMins = 1, restMins = 2))
            r.engine.start()
            r.open(APP)
            r.pass(60_000)
            assertEquals(
                BlockReason.CYCLE_REST,
                r.presenter.shown
                    .single()
                    .second.reason,
            )
            r.open(OTHER)
            r.pass(30_000)
            assertEquals(1, r.presenter.shown.size, "the other app has its own, untouched window")
            assertEquals(30_000L, r.cycles.states[CycleKey("cycle", OTHER)]?.usedMs)
            assertTrue(
                r.cycles.states
                    .getValue(CycleKey("cycle", APP))
                    .lockedUntil != null,
            )
            r.engine.stop()
        }

    @Test fun totalCycleSharesOneWindowBetweenApps() =
        runTest {
            val r = rig(this)
            r.blocks.upsert(
                block("cycle", BlockType.CYCLE, apps = setOf(APP, OTHER), useMins = 1, restMins = 2)
                    .copy(cycleScope = CycleScope.TOTAL),
            )
            r.engine.start()
            r.open(APP)
            r.pass(40_000)
            r.open(OTHER)
            r.pass(20_000)
            assertEquals(
                BlockReason.CYCLE_REST,
                r.presenter.shown
                    .single()
                    .second.reason,
                "the 40 s in one app and 20 s in the other add up to the minute",
            )
            assertEquals(null, r.cycles.states[CycleKey("cycle", APP)])
            assertTrue(
                r.cycles.states
                    .getValue(CycleKey("cycle", CYCLE_TOTAL_PKG))
                    .lockedUntil != null,
            )
            r.engine.stop()
        }

    @Test fun leavingAndReturningContinuesTheSameWindow() =
        runTest {
            val r = rig(this)
            r.blocks.upsert(block("cycle", BlockType.CYCLE, useMins = 1, restMins = 2))
            r.engine.start()
            r.open(APP)
            r.pass(20_000)
            r.open(LAUNCHER)
            r.pass(10 * 60_000L)
            assertEquals(20_000L, r.cycles.states[CycleKey("cycle", APP)]?.usedMs, "time away does not count")
            r.open(APP)
            r.pass(39_000)
            assertTrue(r.presenter.shown.isEmpty())
            r.pass(1_000)
            assertEquals(1, r.presenter.shown.size)
            r.engine.stop()
        }

    @Test fun restSurvivesProcessDeathAndEndsOnTime() =
        runTest {
            val store = MemoryCycleStore()
            val first = rig(this, cycles = store)
            first.blocks.upsert(block("cycle", BlockType.CYCLE, useMins = 1, restMins = 2))
            first.engine.start()
            first.open(APP)
            first.pass(60_000)
            first.engine.stop()
            first.pass(1_000)

            // A new process: fresh engine and caches, same persisted state.
            val second = rig(this, cycles = store)
            second.blocks.upsert(block("cycle", BlockType.CYCLE, useMins = 1, restMins = 2))
            second.engine.start()
            second.open(APP)
            second.pass(1_000)
            assertEquals(
                BlockReason.CYCLE_REST,
                second.presenter.shown
                    .single()
                    .second.reason,
            )
            val dismissedBefore = second.presenter.dismissals
            second.pass(117_000) // lock ends at 180s; now 62s, so this stops 1s short
            assertEquals(
                dismissedBefore,
                second.presenter.dismissals,
                "the lock must hold until lockedUntil",
            )
            assertEquals(1, second.presenter.shown.size)
            second.pass(1_000) // lockedUntil reached
            assertTrue(second.presenter.dismissals > dismissedBefore, "the block screen goes away at lockedUntil")
            second.open(LAUNCHER)
            second.open(APP)
            second.pass(30_000)
            assertEquals(30_000L, store.states[CycleKey("cycle", APP)]?.usedMs, "a fresh window starts after the rest")
            second.engine.stop()
        }

    @Test fun dailyLimitUsesEngineMeasuredForegroundTime() =
        runTest {
            val r = rig(this)
            r.blocks.upsert(block("limit", BlockType.LIMIT, limitMins = 1, period = LimitPeriod.DAILY))
            r.engine.start()
            r.open(APP)
            r.pass(45_000)
            assertTrue(r.presenter.shown.isEmpty())
            r.pass(15_000)
            assertEquals(
                BlockReason.LIMIT_DAILY,
                r.presenter.shown
                    .single()
                    .second.reason,
            )
            r.engine.stop()
        }

    @Test fun appTimerDocksWhileALimitedAppIsInFront() =
        runTest {
            val r = rig(this)
            r.blocks.upsert(block("limit", BlockType.LIMIT, limitMins = 10, period = LimitPeriod.DAILY))
            r.engine.start()
            r.open(APP)
            r.pass(1_000)
            assertEquals(
                listOf(RecordingPresenter.Timer(APP, 10 * 60_000L, 10 * 60_000L, expanded = true)),
                r.presenter.timers,
            )

            // Staying in the app does not show it again; leaving hides it.
            r.pass(10_000)
            assertEquals(1, r.presenter.timers.size)
            assertEquals(0, r.presenter.timerHides)
            r.open(LAUNCHER)
            r.pass(1_000)
            assertEquals(1, r.presenter.timerHides)

            // A quick hop back docks it again, tucked in.
            r.open(APP)
            r.pass(1_000)
            assertEquals(2, r.presenter.timers.size)
            assertEquals(
                false,
                r.presenter.timers
                    .last()
                    .expanded,
            )

            // After the cool-down it opens expanded again, with what is left.
            r.open(LAUNCHER)
            r.pass(60_000)
            r.open(APP)
            r.pass(1_000)
            val last = r.presenter.timers.last()
            assertEquals(true, last.expanded)
            assertTrue(last.remainingMs < 10 * 60_000L - 10_000L, "time used so far is taken off")
            r.engine.stop()
        }

    @Test fun appTimerRespectsTheSettingAndUnlimitedApps() =
        runTest {
            val r = rig(this)
            r.settings.setAppStartTimer(false)
            r.blocks.upsert(block("limit", BlockType.LIMIT, limitMins = 10, period = LimitPeriod.DAILY))
            r.engine.start()
            r.open(APP)
            r.pass(1_000)
            r.open("com.unlimited")
            r.pass(1_000)
            assertTrue(r.presenter.timers.isEmpty())
            r.engine.stop()
        }

    @Test fun breakBlocksEverythingButTheAllowlistAndEndsOnTime() =
        runTest {
            val r = rig(this)
            shadowOf(context.getSystemService(TelecomManager::class.java)).setDefaultDialer(DIALER)
            r.engine.start()
            r.open(APP)
            r.pass(1_000)
            assertTrue(r.presenter.shown.isEmpty(), "no break yet")

            r.breaks.start(5)
            r.pass(1_000)
            val (pkg, decision) = r.presenter.shown.single()
            assertEquals(APP, pkg)
            assertEquals(BlockReason.BREAK, decision.reason)

            r.open(DIALER)
            r.pass(1_000)
            assertEquals(1, r.presenter.shown.size, "the dialer stays reachable during a break")

            r.open(LAUNCHER)
            r.pass(5 * 60_000L)
            r.open(APP)
            r.pass(1_000)
            assertEquals(1, r.presenter.shown.size, "opens normally after the break")
            r.engine.stop()
        }

    @Test fun breakEndIsAnnouncedOnceWhenItRunsOut() =
        runTest {
            val r = rig(this)
            r.engine.start()
            r.breaks.start(5)
            r.pass(5 * 60_000L - 1)
            assertEquals(0, r.breakEnds)
            r.pass(2)
            assertEquals(1, r.breakEnds)
            r.pass(10 * 60_000L)
            assertEquals(1, r.breakEnds)
            r.engine.stop()
        }

    @Test fun breakEndIsStillAnnouncedAfterTheEngineIsRestartedMidBreak() =
        runTest {
            val r = rig(this)
            r.engine.start()
            r.breaks.start(5)
            r.pass(60_000)
            r.engine.stop()
            r.pass(1_000)
            r.engine.start()
            r.pass(5 * 60_000L)
            assertEquals(1, r.breakEnds)
            r.engine.stop()
        }

    @Test fun breakEndedEarlyOrAlreadyElapsedIsNotAnnounced() =
        runTest {
            val r = rig(this)
            r.engine.start()
            r.breaks.start(5)
            r.pass(60_000)
            r.breaks.end()
            r.pass(10 * 60_000L)
            assertEquals(0, r.breakEnds)
            r.engine.stop()

            // An elapsed break that is still stored when the engine starts is old news.
            val again = Rig(this, context).also { it.breaks.start(1) }
            again.pass(2 * 60_000L)
            again.engine.start()
            again.pass(60_000)
            assertEquals(0, again.breakEnds)
            again.engine.stop()
        }

    @Test fun allowlistedAppsAreNeverBlocked() =
        runTest {
            val r = rig(this)
            r.locked.lock(LAUNCHER, BlockTarget.ThisPhone)
            r.locked.lock("com.android.settings", BlockTarget.ThisPhone)
            r.engine.start()
            r.open(LAUNCHER)
            r.pass(1_000)
            r.open("com.android.settings")
            r.pass(1_000)
            assertTrue(r.presenter.shown.isEmpty())
            r.locked.lock(OTHER, BlockTarget.ThisPhone)
            r.open(OTHER)
            r.pass(1_000)
            assertEquals(
                BlockReason.MANUAL_LOCK,
                r.presenter.shown
                    .single()
                    .second.reason,
            )
            r.engine.stop()
        }

    @Test fun alwaysAllowedAppsStayOpenUntilTheyAreRemovedFromTheList() =
        runTest {
            val r = rig(this)
            r.settings.setAllLocked(true)
            r.settings.setAppAlwaysAllowed(APP, true)
            r.engine.start()
            r.open(APP)
            r.pass(1_000)
            assertTrue(r.presenter.shown.isEmpty())
            r.settings.setAppAlwaysAllowed(APP, false)
            r.pass(1_000)
            assertEquals(
                BlockReason.ALL_LOCKED,
                r.presenter.shown
                    .single()
                    .second.reason,
            )
            r.engine.stop()
        }

    @Test fun allAppsLockedBlocksEverythingButTheAllowlistAndSurvivesAnEngineRestart() =
        runTest {
            val r = rig(this)
            r.settings.setAllLocked(true)
            r.engine.start()
            for (allowed in listOf(LAUNCHER, "com.android.settings", "com.android.systemui", context.packageName)) {
                r.open(allowed)
                r.pass(1_000)
            }
            assertTrue(r.presenter.shown.isEmpty(), "the allow list is never locked")
            r.open(APP)
            r.pass(1_000)
            assertEquals(
                BlockReason.ALL_LOCKED,
                r.presenter.shown
                    .single()
                    .second.reason,
            )
            r.engine.stop()

            // The flag is stored with the settings, so a fresh engine (process death) enforces it again.
            r.presenter.shown.clear()
            r.engine.start()
            r.open(OTHER)
            r.pass(1_000)
            assertEquals(
                BlockReason.ALL_LOCKED,
                r.presenter.shown
                    .single()
                    .second.reason,
            )

            r.settings.setAllLocked(false)
            r.pass(2_000)
            r.open(APP)
            r.pass(1_000)
            assertEquals(1, r.presenter.shown.size, "unlocking blocks nothing new")
            r.engine.stop()
        }

    @Test fun stopCancelsEverythingAndLeavesNoPendingWork() =
        runTest {
            val r = rig(this)
            r.blocks.upsert(
                block("sched", BlockType.SCHEDULE, range = TimeRange(LocalTime.of(10, 0), LocalTime.of(11, 0))),
            )
            r.engine.start()
            r.open(APP)
            r.pass(1_000)
            r.engine.stop()

            r.pass(5 * 60_000L)
            assertTrue(r.presenter.shown.isEmpty(), "a stopped engine must not evaluate")
            // Nothing is left in the scheduler: a leaked timer or collector would still be queued.
            // A leaked timer loop would keep this from ever returning (runTest then times out).
            testScheduler.advanceUntilIdle()
        }

    @Test fun startIsIdempotentAndEngineCanRestart() =
        runTest {
            val r = rig(this)
            r.blocks.upsert(block("now", BlockType.NOW, durationMins = 10, startedAt = START))
            r.engine.start()
            r.engine.start()
            r.open(APP)
            r.pass(1_000)
            assertEquals(1, r.presenter.shown.size)
            r.engine.stop()
            r.engine.start()
            r.pass(1_000)
            assertEquals(2, r.presenter.shown.size)
            r.engine.stop()
        }

    @Test fun leavingTheBlockedAppLaterDismissesTheOverlay() =
        runTest {
            val r = rig(this)
            r.locked.lock(APP, BlockTarget.ThisPhone)
            r.engine.start()
            r.open(APP)
            r.pass(5_000)
            assertEquals(0, r.presenter.dismissals)
            r.open(LAUNCHER)
            r.pass(1_000)
            assertEquals(1, r.presenter.dismissals)
            r.engine.stop()
        }

    @Test fun blockScreenThatDisappearedIsShownAgainWithinASecondWithoutANewRecord() =
        runTest {
            val r = rig(this)
            r.locked.lock(APP, BlockTarget.ThisPhone)
            r.engine.start()
            r.open(APP)
            r.pass(1_500)
            assertEquals(1, r.presenter.shown.size)

            // Still "in front" for the tracker, but the block screen was left (e.g. through recents).
            r.presenter.showing = false
            r.pass(1_000)
            assertEquals(2, r.presenter.shown.size)
            assertEquals(1, r.events.size, "the same block is not recorded twice")

            // While the screen is up nothing is shown again.
            r.presenter.showing = true
            r.pass(5_000)
            assertEquals(2, r.presenter.shown.size)
            r.engine.stop()
        }

    @Test fun cycleCreatedMidSessionDoesNotChargeEarlierTime() =
        runTest {
            val r = rig(this)
            r.engine.start()
            r.open(APP)
            r.pass(5 * 60_000L)
            r.blocks.upsert(block("cycle", BlockType.CYCLE, useMins = 1, restMins = 5))
            r.pass(1_000)
            assertTrue(r.presenter.shown.isEmpty(), "five minutes before the rule existed must not count")
            assertTrue((r.cycles.states[CycleKey("cycle", APP)]?.usedMs ?: 0L) <= 1_000L)
            r.engine.stop()
        }

    @Test fun stopBooksTheTimeSinceTheLastEvaluation() =
        runTest {
            val r = rig(this)
            r.blocks.upsert(block("cycle", BlockType.CYCLE, useMins = 10, restMins = 5))
            r.engine.start()
            r.open(APP)
            r.pass(10_000)
            r.engine.stop()
            r.pass(1_000)
            assertEquals(10_000L, r.cycles.states[CycleKey("cycle", APP)]?.usedMs)
            val today =
                r.usage
                    .usage(setOf(APP), r.clock.instant().atZone(ZoneOffset.UTC))
                    .getValue(APP)
                    .todayMs
            assertEquals(10_000L, today)
        }

    @Test fun blockScreenDecisionAllowsOnceStopped() =
        runTest {
            val r = rig(this)
            r.locked.lock(APP, BlockTarget.ThisPhone)
            r.engine.start()
            r.open(APP)
            r.pass(1_000)
            assertTrue(r.engine.decide(APP, r.clock.instant()) is Decision.Block)
            r.engine.stop()
            assertEquals(Decision.Allow, r.engine.decide(APP, r.clock.instant()))
        }

    @Test fun storageFailureDoesNotEndEnforcement() =
        runTest {
            val r = rig(this)
            r.cycles.failSaves = true
            r.failEvents = true
            r.blocks.upsert(block("cycle", BlockType.CYCLE, useMins = 1, restMins = 5))
            r.engine.start()
            r.open(APP)
            r.pass(60_000)
            assertEquals(
                BlockReason.CYCLE_REST,
                r.presenter.shown
                    .single()
                    .second.reason,
            )
            r.engine.stop()
        }

    @Test fun reAddedAppStartsWithFreshCycleState() =
        runTest {
            val r = rig(this)
            r.blocks.upsert(block("cycle", BlockType.CYCLE, useMins = 1, restMins = 5))
            r.engine.start()
            r.open(APP)
            r.pass(60_000)
            assertEquals(1, r.presenter.shown.size)
            r.open(LAUNCHER)
            r.pass(1_000)
            // Removing the app deletes its stored state (Room does that in the DAO); re-adding must not resurrect it.
            r.blocks.upsert(block("cycle", BlockType.CYCLE, apps = setOf(OTHER), useMins = 1, restMins = 5))
            r.pass(1_000)
            r.cycles.states.clear()
            r.blocks.upsert(block("cycle", BlockType.CYCLE, useMins = 1, restMins = 5))
            r.pass(1_000)
            r.open(APP)
            r.pass(1_000)
            assertEquals(1, r.presenter.shown.size, "rest of the old window must be gone")
            r.engine.stop()
        }

    @Test fun failedCycleSaveIsRetriedWhenStopping() =
        runTest {
            val r = rig(this)
            r.blocks.upsert(block("cycle", BlockType.CYCLE, useMins = 10, restMins = 5))
            r.cycles.failSaves = true
            r.engine.start()
            r.open(APP)
            r.pass(30_000)
            assertTrue(r.cycles.states.isEmpty())
            r.cycles.failSaves = false
            r.pass(5_000)
            r.engine.stop()
            r.pass(1_000)
            assertEquals(35_000L, r.cycles.states[CycleKey("cycle", APP)]?.usedMs)
        }

    @Test fun stopBooksUpToTheStopInstant() =
        runTest {
            val r = rig(this)
            r.blocks.upsert(block("cycle", BlockType.CYCLE, useMins = 10, restMins = 5))
            r.engine.start()
            r.open(APP)
            r.pass(10_000)
            r.engine.stop()
            // The shutdown job only runs once time moves on; the extra minute must not be charged.
            r.pass(60_000)
            assertEquals(10_000L, r.cycles.states[CycleKey("cycle", APP)]?.usedMs)
        }
}
