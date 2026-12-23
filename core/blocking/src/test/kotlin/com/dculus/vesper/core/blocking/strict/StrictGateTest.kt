package com.dculus.vesper.core.blocking.strict

import com.dculus.vesper.core.analytics.Analytics
import com.dculus.vesper.core.analytics.AnalyticsEvents
import com.dculus.vesper.core.blocking.engine.MonotonicClock
import com.dculus.vesper.core.blocking.evaluator.CycleKey
import com.dculus.vesper.core.blocking.evaluator.CycleState
import com.dculus.vesper.core.model.AppCategory
import com.dculus.vesper.core.model.Block
import com.dculus.vesper.core.model.BlockSource
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.EMERGENCY_WAIT_MS
import com.dculus.vesper.core.model.EmergencyState
import com.dculus.vesper.core.model.LimitPeriod
import com.dculus.vesper.core.model.Strictness
import com.dculus.vesper.core.testing.FakeAppUsageProvider
import com.dculus.vesper.core.testing.FakeBreakRepository
import com.dculus.vesper.core.testing.FakeCycleStateStore
import com.dculus.vesper.core.testing.FakeEmergencyUnlockRepository
import com.dculus.vesper.core.testing.TestClock
import com.dculus.vesper.core.testing.testStrictGate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class StrictGateTest {
    private val clock = TestClock()
    private var elapsed = 0L
    private var boot = 1
    private val usage = FakeAppUsageProvider()
    private val cycles = FakeCycleStateStore()
    private val breaks = FakeBreakRepository(clock)
    private val events = mutableListOf<Pair<Any?, Any?>>()
    private val analytics =
        object : Analytics {
            override fun track(
                event: String,
                properties: Map<String, Any?>,
            ) {
                assertEquals(AnalyticsEvents.STRICT_CHALLENGE, event)
                events +=
                    properties[AnalyticsEvents.Props.KIND] to properties[AnalyticsEvents.Props.OUTCOME]
            }
        }
    private val gate =
        testStrictGate(
            breaks = breaks,
            clock = clock,
            usage = usage,
            cycles = cycles,
            emergencies = FakeEmergencyUnlockRepository(),
            monotonic = MonotonicClock { elapsed },
            boots = { boot },
            analytics = analytics,
        )

    private val limit =
        Block(
            id = "b",
            target = BlockTarget.ThisPhone,
            type = BlockType.LIMIT,
            name = "n",
            apps = setOf("a"),
            limitMins = 30,
            period = LimitPeriod.DAILY,
            useMins = null,
            restMins = null,
            range = null,
            durationMins = null,
            startedAt = null,
            days = DaysOfWeek.ALL,
            enabled = true,
            createdAt = clock.instant(),
            source = BlockSource.MANUAL,
            strictness = Strictness.LOCKED,
        )
    private val cycle =
        limit.copy(type = BlockType.CYCLE, limitMins = null, period = null, useMins = 10, restMins = 30)

    @Test
    fun `a limit is locked only once it is used up`() =
        runTest {
            assertEquals(Strictness.WAIT, gate.forBlock(limit, null)?.level)
            usage.usedMs["a"] = Duration.ofMinutes(30).toMillis()
            assertEquals(Strictness.LOCKED, gate.forBlock(limit, null)?.level)
        }

    @Test
    fun `taking a category out asks, adding one or a newly installed app does not`() =
        runTest {
            val games = limit.copy(categories = setOf(AppCategory.GAMES), categoryApps = setOf("game"))
            assertEquals(Strictness.WAIT, gate.forBlock(games, games.copy(categories = emptySet()))?.level)
            assertNull(gate.forBlock(games, games.copy(categories = setOf(AppCategory.GAMES, AppCategory.VIDEO))))
            // As the wizard saves it: without the packages, which it never chose.
            assertNull(gate.forBlock(games, games.copy(categoryApps = emptySet())))
        }

    @Test
    fun `time spent in a category's apps counts towards a locked limit`() =
        runTest {
            val games = limit.copy(categories = setOf(AppCategory.GAMES), categoryApps = setOf("game"))
            usage.usedMs["game"] = Duration.ofMinutes(30).toMillis()
            assertEquals(Strictness.LOCKED, gate.forBlock(games, null)?.level)
        }

    @Test
    fun `a resting cycle is in force`() =
        runTest {
            cycles.states[CycleKey("b", "a")] = CycleState(lockedUntil = clock.instant().plusSeconds(60))
            assertEquals(Strictness.LOCKED, gate.forBlock(cycle, cycle.copy(enabled = false))?.level)
        }

    @Test
    fun `changing a cycle rule that would end a rest asks, even when it looks tighter`() =
        runTest {
            val longer = cycle.copy(restMins = 60)
            assertNull(gate.forBlock(cycle, longer))
            cycles.states[CycleKey("b", "a")] = CycleState(lockedUntil = clock.instant().plusSeconds(60))
            assertEquals(Strictness.LOCKED, gate.forBlock(cycle, longer)?.level)
            assertNull(gate.forBlock(cycle, cycle.copy(apps = setOf("a", "c"))))
        }

    @Test
    fun `a child's block and an off block never ask`() =
        runTest {
            assertNull(gate.forBlock(limit.copy(target = BlockTarget.Device("d")), null))
            assertNull(gate.forBlock(limit.copy(strictness = Strictness.OFF), null))
        }

    @Test
    fun `only a running strict break asks to be ended or to let an app through`() =
        runTest {
            assertNull(gate.forEndingBreak())
            breaks.start(10)
            assertNull(gate.forEndingBreak())
            assertNull(gate.forAllowingApp("a"))
            breaks.start(10, Strictness.WAIT)
            assertEquals(Strictness.WAIT, gate.forEndingBreak()?.level)
            assertEquals("allow:a", gate.forAllowingApp("a")?.subject)
            clock.advance(Duration.ofMinutes(11))
            assertNull(gate.forEndingBreak())
        }

    private fun TestScope.controller(): StrictChallengeController {
        val controller = gate.controller(backgroundScope)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { controller.state.collect {} }
        return controller
    }

    private var done = 0

    private suspend fun StrictChallengeController.ask(block: Block = limit) =
        guard(check = { gate.forBlock(block, null) }, action = { done++ })

    @Test
    fun `passing the wait makes the change once`() =
        runTest {
            val controller = controller()
            controller.ask()
            runCurrent()
            assertEquals(Strictness.WAIT, controller.state.value?.level)
            assertEquals(0, done)
            controller.pass()
            controller.pass()
            runCurrent()
            assertEquals(1, done)
            assertNull(controller.state.value)
            assertEquals(listOf<Pair<Any?, Any?>>("wait" to "passed"), events)
        }

    @Test
    fun `a block that came into force during the wait stays locked`() =
        runTest {
            val controller = controller()
            controller.ask()
            usage.usedMs["a"] = Duration.ofMinutes(30).toMillis()
            controller.pass()
            runCurrent()
            assertEquals(0, done)
            assertEquals(Strictness.LOCKED, controller.state.value?.level)
            controller.pass()
            runCurrent()
            assertEquals(0, done)
        }

    @Test
    fun `keeping it is counted as abandoned`() =
        runTest {
            val controller = controller()
            controller.ask()
            controller.cancel()
            runCurrent()
            assertEquals(0, done)
            assertNull(controller.state.value)
            assertEquals(listOf<Pair<Any?, Any?>>("wait" to "abandoned"), events)
        }

    @Test
    fun `the emergency unlock takes five minutes since boot, whatever the clock says`() =
        runTest {
            usage.usedMs["a"] = Duration.ofMinutes(30).toMillis()
            val controller = controller()
            controller.ask()
            controller.startEmergency()
            runCurrent()
            assertEquals(EmergencyState.Waiting(EMERGENCY_WAIT_MS), controller.state.value?.emergency)

            clock.advance(Duration.ofHours(5))
            controller.useEmergency()
            runCurrent()
            assertEquals(0, done)

            // Leaving and asking again finds the same wait, further on.
            controller.cancel()
            elapsed = EMERGENCY_WAIT_MS
            clock.advance(Duration.ofHours(-5))
            controller.ask()
            controller.startEmergency()
            runCurrent()
            assertEquals(EmergencyState.Ready, controller.state.value?.emergency)
            controller.useEmergency()
            runCurrent()
            assertEquals(1, done)
            assertEquals("locked" to "emergency", events.last())

            // It was for that one change.
            controller.ask()
            controller.useEmergency()
            runCurrent()
            assertEquals(1, done)
        }

    @Test
    fun `a reboot cancels the emergency wait`() =
        runTest {
            val controller = controller()
            controller.ask()
            controller.startEmergency()
            runCurrent()
            elapsed = EMERGENCY_WAIT_MS
            boot = 2
            controller.useEmergency()
            runCurrent()
            assertEquals(0, done)
        }
}
