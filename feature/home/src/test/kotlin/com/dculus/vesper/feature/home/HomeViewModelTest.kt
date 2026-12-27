package com.dculus.vesper.feature.home

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.dculus.vesper.core.analytics.Analytics
import com.dculus.vesper.core.analytics.NoAnalytics
import com.dculus.vesper.core.blocking.strict.StrictGate
import com.dculus.vesper.core.data.repository.BlockRepository
import com.dculus.vesper.core.data.repository.BreakRepository
import com.dculus.vesper.core.data.repository.SettingsRepository
import com.dculus.vesper.core.model.AppInfo
import com.dculus.vesper.core.model.Block
import com.dculus.vesper.core.model.BlockSource
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.model.DEFAULT_SCREEN_TIME_GOAL_MINS
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.GoalNote
import com.dculus.vesper.core.model.LimitPeriod
import com.dculus.vesper.core.model.Strictness
import com.dculus.vesper.core.testing.FakeAccountProfileRepository
import com.dculus.vesper.core.testing.FakeBlockRepository
import com.dculus.vesper.core.testing.FakeBreakRepository
import com.dculus.vesper.core.testing.FakeLinkedDevicesRepository
import com.dculus.vesper.core.testing.FakeLockedAppsRepository
import com.dculus.vesper.core.testing.FakePermissionsRepository
import com.dculus.vesper.core.testing.FakeSettingsRepository
import com.dculus.vesper.core.testing.testStrictGate
import com.dculus.vesper.core.usage.DayUsageStats
import com.dculus.vesper.core.usage.UsageAverages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private class VirtualClock(
        private val scheduler: TestCoroutineScheduler,
    ) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId): Clock = this

        override fun instant(): Instant = START.plusMillis(scheduler.currentTime)
    }

    private class Env(
        val usage: FakeUsage = FakeUsage(),
        val access: FakeUsageAccess = FakeUsageAccess(),
        val blocks: FakeBlockRepository = FakeBlockRepository(),
        val installed: FakeInstalledApps = FakeInstalledApps(),
        val devices: FakeLinkedDevicesRepository = FakeLinkedDevicesRepository(),
        val profile: FakeAccountProfileRepository = FakeAccountProfileRepository(),
        val settings: FakeSettingsRepository = FakeSettingsRepository(),
        val locked: FakeLockedAppsRepository = FakeLockedAppsRepository(),
        val permissions: FakePermissionsRepository = FakePermissionsRepository(),
    )

    /** Lets the pending flow work run, then returns the newest state the turbine received. */
    private fun ReceiveTurbine<HomeUiState>.latest(scheduler: TestCoroutineScheduler): HomeUiState {
        scheduler.runCurrent()
        return expectMostRecentItem()
    }

    private fun viewModel(
        clock: Clock,
        env: Env = Env(),
        breaks: BreakRepository = FakeBreakRepository(clock),
        blocks: BlockRepository = env.blocks,
        settings: SettingsRepository = env.settings,
        analytics: Analytics = NoAnalytics,
        gate: StrictGate = testStrictGate(breaks, clock),
    ) = HomeViewModel(
        breaks,
        clock,
        env.usage,
        env.access,
        blocks,
        env.installed,
        env.devices,
        env.profile,
        settings,
        gate,
        env.locked,
        env.permissions,
        analytics,
    )

    @Before fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun idleWithoutABreak() =
        runTest {
            val clock = VirtualClock(testScheduler)
            val vm = viewModel(clock)
            vm.breakUi.test { assertEquals(BreakUi.Idle, awaitItem()) }
        }

    @Test fun startedBreakCountsDownAndEndsByItself() =
        runTest {
            val clock = VirtualClock(testScheduler)
            val breaks = FakeBreakRepository(clock)
            val vm = viewModel(clock, breaks = breaks)
            vm.breakUi.test {
                assertEquals(BreakUi.Idle, awaitItem())
                vm.startBreak(5)
                testScheduler.runCurrent()
                assertEquals(BreakUi.Active(300_000, 300_000), awaitItem())
                testScheduler.advanceTimeBy(1_000)
                testScheduler.runCurrent()
                assertEquals(BreakUi.Active(299_000, 300_000), awaitItem())
                testScheduler.advanceTimeBy(299_000)
                testScheduler.runCurrent()
                cancelAndConsumeRemainingEvents().let { events ->
                    val last = events.filterIsInstance<app.cash.turbine.Event.Item<BreakUi>>().last().value
                    assertEquals(BreakUi.Idle, last)
                }
            }
        }

    @Test fun resumesFromTheStoredEndTimeAfterTheViewModelIsRecreated() =
        runTest {
            val clock = VirtualClock(testScheduler)
            val breaks = FakeBreakRepository(clock)
            breaks.start(10)
            testScheduler.advanceTimeBy(4 * 60_000L)
            // A new ViewModel (process death) reads the same stored break.
            val vm = viewModel(clock, breaks = breaks)
            vm.breakUi.test {
                skipItems(1)
                val active = awaitItem()
                assertIs<BreakUi.Active>(active)
                assertEquals(6 * 60_000L, active.remainingMs)
                assertEquals("6:00", active.countdown)
            }
        }

    @Test fun endBreakReturnsToIdle() =
        runTest {
            val clock = VirtualClock(testScheduler)
            val breaks = FakeBreakRepository(clock)
            breaks.start(30)
            val vm = viewModel(clock, breaks = breaks)
            vm.breakUi.test {
                skipItems(1)
                assertIs<BreakUi.Active>(awaitItem())
                vm.endBreak()
                testScheduler.runCurrent()
                assertEquals(BreakUi.Idle, awaitItem())
            }
        }

    @Test fun aStrictBreakIsNotEndedUntilTheChallengeIsPassed() =
        runTest {
            val clock = VirtualClock(testScheduler)
            val breaks = FakeBreakRepository(clock)
            val vm = viewModel(clock, breaks = breaks)
            vm.startBreak(30, Strictness.WAIT)
            testScheduler.runCurrent()
            vm.strict.state.test {
                assertNull(awaitItem())
                vm.endBreak()
                assertEquals(Strictness.WAIT, awaitItem()?.level)
                assertEquals(Strictness.WAIT, breaks.observe().first()?.strictness)
                vm.strict.pass()
                testScheduler.runCurrent()
                assertNull(awaitItem())
                assertNull(breaks.observe().first())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test fun switchingOffAStrictBlockAsksFirstAndSwitchingItOnDoesNot() =
        runTest {
            val env = Env()
            val block = strictBlock()
            env.blocks.upsert(block)
            val vm = viewModel(VirtualClock(testScheduler), env)
            vm.strict.state.test {
                assertNull(awaitItem())
                vm.setBlockEnabled(block.id, false)
                assertEquals(Strictness.TYPE, awaitItem()?.level)
                assertEquals(true, env.blocks.get(block.id)?.enabled)
                vm.strict.cancel()
                assertNull(awaitItem())
                env.blocks.setEnabled(block.id, false)
                vm.setBlockEnabled(block.id, true)
                testScheduler.runCurrent()
                assertEquals(true, env.blocks.get(block.id)?.enabled)
                expectNoEvents()
            }
        }

    /** Collects the dashboard for one test and returns a reader of the warning flag. */
    private fun TestScope.warning(vm: HomeViewModel): () -> Boolean {
        backgroundScope.launch { vm.state.collect {} }
        return {
            testScheduler.runCurrent()
            vm.state.value.blockingOff
        }
    }

    @Test fun theWarningShowsForAnEnabledBlockNothingCanEnforceAndGoesOnceGranted() =
        runTest {
            val env = Env()
            env.permissions.revokeAll()
            val off = warning(viewModel(VirtualClock(testScheduler), env))
            assertEquals(false, off())

            env.blocks.upsert(strictBlock().copy(enabled = false))
            assertEquals(false, off())

            env.blocks.setEnabled("strict", true)
            assertEquals(true, off())

            env.permissions.grantAll()
            assertEquals(false, off())
        }

    @Test fun theWarningShowsForALockedAppOfThisPhoneOnly() =
        runTest {
            val env = Env()
            env.permissions.revokeAll()
            val off = warning(viewModel(VirtualClock(testScheduler), env))

            env.locked.lock("a", BlockTarget.Device("d1"))
            assertEquals(false, off())

            env.locked.lock("a", BlockTarget.ThisPhone)
            assertEquals(true, off())
        }

    @Test fun theWarningShowsForABreakUntilItEnds() =
        runTest {
            val env = Env()
            env.permissions.revokeAll()
            val clock = VirtualClock(testScheduler)
            val breaks = FakeBreakRepository(clock)
            val off = warning(viewModel(clock, env, breaks = breaks))

            breaks.start(5)
            assertEquals(true, off())

            testScheduler.advanceTimeBy(5 * 60_000L)
            assertEquals(false, off())
        }

    private fun strictBlock() =
        Block(
            id = "strict",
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
            createdAt = Instant.EPOCH,
            source = BlockSource.MANUAL,
            strictness = Strictness.TYPE,
        )

    @Test fun startReportsSuccessOnlyOnceTheBreakIsStored() =
        runTest {
            val clock = VirtualClock(testScheduler)
            val vm = viewModel(clock)
            vm.events.test {
                vm.startBreak(15)
                assertEquals(HomeEvent.BreakStarted(15), awaitItem())
            }
        }

    @Test fun failedWritesAreReportedInsteadOfCrashing() =
        runTest {
            val clock = VirtualClock(testScheduler)
            val failing =
                object : BreakRepository by FakeBreakRepository(clock) {
                    override suspend fun start(
                        mins: Int,
                        strictness: Strictness,
                    ) = error("disk full")

                    override suspend fun end() = error("disk full")
                }
            val vm = viewModel(clock, breaks = failing)
            vm.events.test {
                vm.startBreak(15)
                assertEquals(HomeEvent.BreakFailed, awaitItem())
                vm.endBreak()
                assertEquals(HomeEvent.BreakFailed, awaitItem())
            }
        }

    @Test fun headerShowsTheDateAndTheAccountsFirstName() =
        runTest {
            val clock = VirtualClock(testScheduler)
            val env = Env(profile = FakeAccountProfileRepository("Natheesh"))
            val vm = viewModel(clock, env)
            vm.state.test {
                val header = latest(testScheduler).header
                assertEquals(LocalDate.of(2026, 10, 8), header.date)
                assertEquals("Natheesh", header.firstName)
                assertEquals("N", header.initial)
            }
        }

    @Test fun headerHasNoNameWithoutAnAccount() =
        runTest {
            val vm = viewModel(VirtualClock(testScheduler))
            vm.state.test {
                val header = latest(testScheduler).header
                assertNull(header.firstName)
                assertNull(header.initial)
            }
        }

    @Test fun currentHourMovesWithTheClock() =
        runTest {
            val vm = viewModel(VirtualClock(testScheduler))
            vm.state.test {
                assertEquals(10, assertIs<GaugeUi.Ready>(latest(testScheduler).gauge).currentHour)
                testScheduler.advanceTimeBy(60 * 60_000L)
                testScheduler.runCurrent()
                assertEquals(11, assertIs<GaugeUi.Ready>(latest(testScheduler).gauge).currentHour)
            }
        }

    private class RecordingAnalytics : Analytics {
        val events = mutableListOf<Pair<String, Map<String, Any?>>>()

        override fun track(
            event: String,
            properties: Map<String, Any?>,
        ) {
            events += event to properties
        }
    }

    @Test fun savingAGoalStoresItReportsItAndUpdatesTheGauge() =
        runTest {
            val env = Env(usage = FakeUsage(typicalDay()))
            val analytics = RecordingAnalytics()
            val vm = viewModel(VirtualClock(testScheduler), env, analytics = analytics)
            vm.state.test {
                latest(testScheduler)
                vm.events.test {
                    vm.setGoal(120)
                    assertEquals(HomeEvent.GoalSaved, awaitItem())
                }
                val gauge = assertIs<GaugeUi.Ready>(latest(testScheduler).gauge)
                assertEquals(120, gauge.goalMins)
                assertEquals(GoalNote.Over(27), gauge.goalNote)
            }
            assertEquals(120, env.settings.screenTimeGoalMins.first())
            assertEquals(
                listOf<Pair<String, Map<String, Any?>>>("goal_changed" to mapOf("minutes" to 120L)),
                analytics.events,
            )
        }

    @Test fun aGoalThatCannotBeStoredIsReportedAndNotTracked() =
        runTest {
            val env = Env()
            val failing =
                object : SettingsRepository by env.settings {
                    override suspend fun setScreenTimeGoalMins(mins: Int) = error("disk full")
                }
            val analytics = RecordingAnalytics()
            val vm = viewModel(VirtualClock(testScheduler), env, settings = failing, analytics = analytics)
            vm.events.test {
                vm.setGoal(120)
                assertEquals(HomeEvent.GoalFailed, awaitItem())
            }
            assertTrue(analytics.events.isEmpty())
        }

    @Test fun goalFollowsTheSetting() =
        runTest {
            val env = Env(usage = FakeUsage(typicalDay()))
            env.settings.setScreenTimeGoalMins(120)
            val vm = viewModel(VirtualClock(testScheduler), env)
            vm.state.test {
                val gauge = assertIs<GaugeUi.Ready>(latest(testScheduler).gauge)
                assertEquals(120, gauge.goalMins)
                assertEquals(GoalNote.Over(27), gauge.goalNote)
            }
        }

    @Test fun mostUsedUsesTheLauncherLabelAndIsNullOnAnEmptyDay() =
        runTest {
            val installed = FakeInstalledApps(listOf(AppInfo(pkg("whatsapp"), "WhatsApp")))
            val vm = viewModel(VirtualClock(testScheduler), Env(usage = FakeUsage(typicalDay()), installed = installed))
            vm.state.test {
                assertEquals(
                    MostUsedUi(pkg("whatsapp"), "WhatsApp", 68),
                    assertIs<GaugeUi.Ready>(latest(testScheduler).gauge).mostUsed,
                )
            }
            val empty = viewModel(VirtualClock(testScheduler))
            empty.state.test { assertNull(assertIs<GaugeUi.Ready>(latest(testScheduler).gauge).mostUsed) }
        }

    @Test fun endingTheBreakReportsItOnceStored() =
        runTest {
            val clock = VirtualClock(testScheduler)
            val breaks = FakeBreakRepository(clock)
            breaks.start(30)
            val vm = viewModel(clock, breaks = breaks)
            vm.events.test {
                vm.endBreak()
                assertEquals(HomeEvent.BreakEnded, awaitItem())
            }
        }

    @Test fun gaugeShowsTodayAgainstTheAverage() =
        runTest {
            val env = Env(usage = FakeUsage(typicalDay(), averages(139), blocked = 12))
            val vm = viewModel(VirtualClock(testScheduler), env)
            vm.state.test {
                val gauge = assertIs<GaugeUi.Ready>(latest(testScheduler).gauge)
                assertEquals(147, gauge.totalMins)
                assertEquals(139, gauge.avgMins)
                assertEquals(8, gauge.deltaMins)
                assertEquals(63, gauge.launches)
                assertEquals(48, gauge.unlocks)
                assertEquals(12, gauge.blocked)
                assertEquals(24, gauge.hourlyMins.size)
                assertEquals(10, gauge.currentHour)
                assertEquals(PrototypeHours[10], gauge.hourlyMins[10])
                // The busiest app of the sample day is WhatsApp (68 min); no launcher label, so the fallback name.
                assertEquals(MostUsedUi(pkg("whatsapp"), "Whatsapp", 68), gauge.mostUsed)
                assertEquals(DEFAULT_SCREEN_TIME_GOAL_MINS, gauge.goalMins)
            }
        }

    @Test fun gaugeHasNoAverageBeforeAnyCompleteDay() =
        runTest {
            val env = Env(usage = FakeUsage(typicalDay(), UsageAverages.NONE))
            val vm = viewModel(VirtualClock(testScheduler), env)
            vm.state.test {
                val gauge = assertIs<GaugeUi.Ready>(latest(testScheduler).gauge)
                assertNull(gauge.avgMins)
                assertNull(gauge.deltaMins)
            }
        }

    @Test fun gaugeAsksForUsageAccessWhenItIsOff() =
        runTest {
            val env = Env(usage = FakeUsage(typicalDay(), averages(139)), access = FakeUsageAccess(granted = false))
            val vm = viewModel(VirtualClock(testScheduler), env)
            vm.state.test { assertEquals(GaugeUi.NoAccess, latest(testScheduler).gauge) }
        }

    @Test fun grantingAccessInSettingsShowsTheGaugeOnResume() =
        runTest {
            val env = Env(usage = FakeUsage(typicalDay(), averages(139)), access = FakeUsageAccess(granted = false))
            val vm = viewModel(VirtualClock(testScheduler), env)
            vm.state.test {
                assertEquals(GaugeUi.NoAccess, latest(testScheduler).gauge)
                env.access.granted = true
                vm.refreshUsageAccess()
                testScheduler.runCurrent()
                assertIs<GaugeUi.Ready>(latest(testScheduler).gauge)
                assertEquals(1, env.usage.refreshes)
                assertEquals(1, env.usage.backfills)
            }
        }

    @Test fun failedBackfillIsRetriedOnTheNextResume() =
        runTest {
            val env = Env(access = FakeUsageAccess(granted = false))
            env.usage.failBackfill = true
            val vm = viewModel(VirtualClock(testScheduler), env)
            vm.state.test {
                latest(testScheduler)
                env.access.granted = true
                vm.refreshUsageAccess()
                testScheduler.runCurrent()
                env.usage.failBackfill = false
                vm.refreshUsageAccess()
                testScheduler.runCurrent()
                vm.refreshUsageAccess()
                testScheduler.runCurrent()
                assertEquals(2, env.usage.backfills)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test fun shortSessionsStillLightTheirHour() =
        runTest {
            val short = DayUsageStats.empty(TestDay).copy(hourlyMillis = List(24) { if (it == 9) 30_000L else 0L })
            val vm = viewModel(VirtualClock(testScheduler), Env(usage = FakeUsage(short)))
            vm.state.test {
                val gauge = assertIs<GaugeUi.Ready>(latest(testScheduler).gauge)
                assertEquals(1, gauge.hourlyMins[9])
            }
        }

    @Test fun ordinaryResumesDoNotBackfillAgain() =
        runTest {
            val env = Env()
            val vm = viewModel(VirtualClock(testScheduler), env)
            vm.state.test {
                latest(testScheduler)
                vm.refreshUsageAccess()
                vm.refreshUsageAccess()
                testScheduler.runCurrent()
                assertEquals(0, env.usage.backfills)
            }
        }

    @Test fun usageSettingsIntentComesFromTheAccessChecker() {
        val env = Env()
        val vm = viewModel(VirtualClock(TestCoroutineScheduler()), env)
        assertSame(env.access.intent, vm.usageSettingsIntent())
    }

    @Test fun listsThisPhonesBlocksWithAppLabels() =
        runTest {
            val env = Env(installed = FakeInstalledApps(listOf(AppInfo(pkg("instagram"), "Instagram"))))
            env.blocks.upsert(cycleBlock())
            env.blocks.upsert(scheduleBlock())
            env.blocks.upsert(cycleBlock(id = "child", target = BlockTarget.Device("d1")))
            val vm = viewModel(VirtualClock(testScheduler), env)
            vm.state.test {
                val rows = latest(testScheduler).blocks
                assertEquals(listOf("b1", "b3"), rows.map { it.block.id })
                // Instagram is installed; YouTube is not and falls back to the prototype name.
                assertEquals(listOf("Instagram", "Youtube"), rows.first().appLabels)
            }
        }

    @Test fun togglingABlockStoresIt() =
        runTest {
            val env = Env()
            env.blocks.upsert(cycleBlock())
            val vm = viewModel(VirtualClock(testScheduler), env)
            vm.setBlockEnabled("b1", false)
            testScheduler.runCurrent()
            assertEquals(false, env.blocks.get("b1")?.enabled)
        }

    @Test fun failedBlockToggleIsReported() =
        runTest {
            val clock = VirtualClock(testScheduler)
            val failing =
                object : BlockRepository by FakeBlockRepository() {
                    override suspend fun setEnabled(
                        id: String,
                        enabled: Boolean,
                    ) = error("disk full")
                }
            val vm = viewModel(clock, blocks = failing)
            vm.events.test {
                vm.setBlockEnabled("b1", true)
                assertEquals(HomeEvent.BlockToggleFailed, awaitItem())
            }
        }

    @Test fun linkedPhonesAreListed() =
        runTest {
            val env = Env(devices = FakeLinkedDevicesRepository(listOf(device(alerts = 1))))
            val vm = viewModel(VirtualClock(testScheduler), env)
            vm.state.test { assertEquals(listOf("d1"), latest(testScheduler).devices.map { it.id }) }
        }

    private companion object {
        val START: Instant = Instant.parse("2026-10-08T10:00:00Z")
    }
}
