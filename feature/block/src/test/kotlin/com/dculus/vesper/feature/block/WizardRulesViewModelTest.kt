package com.dculus.vesper.feature.block

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.dculus.vesper.core.model.AppCategory
import com.dculus.vesper.core.model.BlockDraft
import com.dculus.vesper.core.model.BlockSentence
import com.dculus.vesper.core.model.BlockSource
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.DaysText
import com.dculus.vesper.core.model.LimitPeriod
import com.dculus.vesper.core.model.Strictness
import com.dculus.vesper.core.model.SummaryApps
import com.dculus.vesper.core.model.TimeRange
import com.dculus.vesper.core.sync.FakeDeviceBlocksRepository
import com.dculus.vesper.core.testing.FakeBlockRepository
import com.dculus.vesper.core.testing.FakeLinkedDevicesRepository
import com.dculus.vesper.core.testing.FakePermissionsRepository
import com.dculus.vesper.core.testing.FakeSettingsRepository
import com.dculus.vesper.core.testing.MainDispatcherRule
import com.dculus.vesper.core.testing.TestClock
import com.dculus.vesper.core.testing.testStrictGate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.Instant

/** Step 3 of the wizard: editing the rules, the summary, and saving the block. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class WizardRulesViewModelTest {
    @get:Rule
    val main = MainDispatcherRule(UnconfinedTestDispatcher())

    private val blocks = FakeBlockRepository()
    private val clock = TestClock()
    private val devices = FakeLinkedDevicesRepository()
    private val deviceRepo = FakeDeviceBlocksRepository()

    private fun viewModel(
        handle: SavedStateHandle = SavedStateHandle(),
        failingSave: Boolean = false,
        apps: List<TargetApp> = defaultApps(),
    ) = WizardViewModel(
        handle,
        FakeTargetApps(apps),
        devices,
        if (failingSave) FailingBlocks() else blocks,
        noDeviceBlocks(deviceRepo),
        clock,
        testStrictGate(),
        FakePermissionsRepository(),
    )

    private val two = SummaryApps(listOf("Instagram", "YouTube"))

    private fun WizardViewModel.toRules(type: BlockType) {
        pickType(type)
        next()
        next()
    }

    @Test
    fun aPauseBlockSavesItsSeconds() =
        runTest {
            val vm = viewModel()
            vm.toRules(BlockType.PAUSE)
            vm.setPauseSecs(20)
            assertEquals(
                BlockSentence.Pause(two, 20, DaysText.Weekdays),
                vm.state.value.summary,
            )
            vm.next()
            val saved = blocks.observeByTarget(BlockTarget.ThisPhone).first().single()
            assertEquals(BlockType.PAUSE, saved.type)
            assertEquals(20, saved.pauseSecs)
            assertNull(saved.limitMins)
        }

    @Test
    fun summaryFollowsTheDraft() {
        val vm = viewModel()
        vm.toRules(BlockType.LIMIT)
        assertEquals(
            BlockSentence.Limit(two, 30, LimitPeriod.DAILY, DaysText.Weekdays),
            vm.state.value.summary,
        )
        vm.setPeriod(LimitPeriod.HOURLY)
        vm.setMins(15)
        vm.toggleDay(DayOfWeek.SATURDAY)
        assertEquals(
            BlockSentence.Limit(
                two,
                15,
                LimitPeriod.HOURLY,
                DaysText.Listed(DayOfWeek.entries - DayOfWeek.SUNDAY),
            ),
            vm.state.value.summary,
        )
    }

    @Test
    fun summaryTruncatesLongAppLists() {
        val vm = viewModel()
        vm.toRules(BlockType.LIMIT)
        vm.toggleApp(pkg("reddit"))
        vm.toggleApp(pkg("x"))
        assertEquals(
            BlockSentence.Limit(two.copy(more = 2), 30, LimitPeriod.DAILY, DaysText.Weekdays),
            vm.state.value.summary,
        )
    }

    @Test
    fun cycleDialEditsTheSelectedHalf() {
        val vm = viewModel()
        vm.toRules(BlockType.CYCLE)
        vm.setCycleValue(15)
        vm.selectCycleEdit(CycleEdit.REST)
        vm.setCycleValue(60)
        assertEquals(15, vm.state.value.draft.use)
        assertEquals(60, vm.state.value.draft.rest)
    }

    @Test
    fun pickingATypeResetsTheCycleTab() {
        val vm = viewModel()
        vm.selectCycleEdit(CycleEdit.REST)
        vm.pickType(BlockType.CYCLE)
        assertEquals(CycleEdit.USE, vm.state.value.cycleEdit)
    }

    @Test
    fun daysToggleOnAndOff() {
        val vm = viewModel()
        vm.toggleDay(DayOfWeek.SUNDAY)
        assertTrue(DayOfWeek.SUNDAY in vm.state.value.draft.days)
        vm.toggleDay(DayOfWeek.SUNDAY)
        assertEquals(DaysOfWeek.WEEKDAYS, vm.state.value.draft.days)
    }

    @Test
    fun schedulePresetsSetTheRangeAndOnlyWorkAndSchoolSetWeekdays() {
        val vm = viewModel()
        vm.toRules(BlockType.SCHEDULE)
        vm.setDays(DaysOfWeek.ALL)
        vm.pickSchedulePreset(SchedulePreset.Dinner)
        assertEquals(TimeRange.parse("19:00–20:30"), vm.state.value.draft.range)
        assertEquals(DaysOfWeek.ALL, vm.state.value.draft.days)
        vm.pickSchedulePreset(SchedulePreset.School)
        assertEquals(TimeRange.parse("08:00–15:00"), vm.state.value.draft.range)
        assertEquals(DaysOfWeek.WEEKDAYS, vm.state.value.draft.days)
        vm.setDays(DaysOfWeek.WEEKENDS)
        vm.pickSchedulePreset(SchedulePreset.Work)
        assertEquals(TimeRange.parse("09:00–17:00"), vm.state.value.draft.range)
        assertEquals(DaysOfWeek.WEEKDAYS, vm.state.value.draft.days)
        vm.setDays(DaysOfWeek.WEEKENDS)
        vm.pickSchedulePreset(SchedulePreset.Night)
        assertEquals(DaysOfWeek.WEEKENDS, vm.state.value.draft.days)
    }

    @Test
    fun turnOnSavesAnEnabledLimitBlockAndEmitsTheToast() =
        runTest {
            val vm = viewModel()
            vm.toRules(BlockType.LIMIT)
            vm.setPeriod(LimitPeriod.HOURLY)
            vm.setMins(45)
            vm.events.test {
                vm.next()
                assertEquals(WizardEvent.Saved(deviceId = null, name = "Time limit", targetName = null), awaitItem())
            }
            val b = blocks.observeByTarget(BlockTarget.ThisPhone).first().single()
            assertEquals(BlockType.LIMIT, b.type)
            assertEquals("Time limit", b.name)
            assertEquals(45, b.limitMins)
            assertEquals(LimitPeriod.HOURLY, b.period)
            assertEquals(setOf(pkg("instagram"), pkg("youtube")), b.apps)
            assertTrue(b.enabled)
            assertEquals(BlockSource.MANUAL, b.source)
            assertNull(b.useMins)
            assertNull(b.startedAt)
        }

    @Test
    fun cycleScheduleAndNowStoreOnlyTheirOwnFields() =
        runTest {
            val cycle = viewModel()
            cycle.toRules(BlockType.CYCLE)
            cycle.next()
            val schedule = viewModel()
            schedule.toRules(BlockType.SCHEDULE)
            schedule.setRange(TimeRange.parse("22:00–07:00"))
            schedule.next()
            val all = blocks.observeByTarget(BlockTarget.ThisPhone).first()
            val c = all.single { it.type == BlockType.CYCLE }
            assertEquals(10, c.useMins)
            assertEquals(30, c.restMins)
            assertNull(c.limitMins)
            assertNull(c.range)
            val s = all.single { it.type == BlockType.SCHEDULE }
            assertEquals(TimeRange.parse("22:00–07:00"), s.range)
            assertEquals("Scheduled block", s.name)
            assertEquals(DaysOfWeek.WEEKDAYS, s.days)
        }

    @Test
    fun blockNowStartsAtTheClockTime() =
        runTest {
            val at = Instant.parse("2026-03-04T10:15:00Z")
            clock.set(at)
            val vm = viewModel()
            vm.toRules(BlockType.NOW)
            vm.setNow(90)
            vm.next()
            val b = blocks.observeByTarget(BlockTarget.ThisPhone).first().single()
            assertEquals(BlockType.NOW, b.type)
            assertEquals(90, b.durationMins)
            assertEquals(at, b.startedAt)
            assertEquals("Quick block", b.name)
            assertTrue(b.enabled)
        }

    @Test
    fun templateBlocksAreMarkedAsTemplates() =
        runTest {
            val vm = viewModel(SavedStateHandle(mapOf("prefill" to "bedtime")))
            vm.next()
            assertEquals(
                BlockSource.TEMPLATE,
                blocks
                    .observeByTarget(BlockTarget.ThisPhone)
                    .first()
                    .single()
                    .source,
            )
        }

    @Test
    fun anExamModeBlockIsSavedWithItsCategoriesScheduleAndStrictness() =
        runTest {
            val vm = viewModel(SavedStateHandle(mapOf("prefill" to "exam_mode")))
            vm.next()
            val b = blocks.observeByTarget(BlockTarget.ThisPhone).first().single()
            assertEquals(BlockType.SCHEDULE, b.type)
            assertEquals(setOf(AppCategory.SOCIAL, AppCategory.GAMES), b.categories)
            assertEquals(Strictness.WAIT, b.strictness)
            assertEquals(TimeRange.parse("09:00–21:00"), b.range)
            assertEquals(DaysOfWeek.ALL, b.days)
            assertEquals(BlockSource.TEMPLATE, b.source)
            assertTrue(b.enabled)
        }

    @Test
    fun aBlockForAChildPhoneNamesTheDeviceAndIsStoredForIt() =
        runTest {
            devices.devices.value = listOf(device())
            val vm = viewModel(SavedStateHandle(mapOf("target" to "d1", "prefill" to "social_limit")))
            vm.events.test {
                vm.next()
                assertEquals(WizardEvent.Saved("d1", "Time limit", "Aarav's phone"), awaitItem())
            }
            assertEquals(1, blocks.observeByTarget(BlockTarget.Device("d1")).first().size)
        }

    @Test
    fun turnOnTwiceSavesOnce() =
        runTest {
            val vm = viewModel()
            vm.toRules(BlockType.NOW)
            vm.next()
            vm.next()
            assertEquals(1, blocks.observeByTarget(BlockTarget.ThisPhone).first().size)
        }

    @Test
    fun turnOnWithNoAppsAsksForOne() =
        runTest {
            val vm = viewModel(SavedStateHandle(mapOf("prefill" to "social_limit")))
            vm.toggleApp(pkg("instagram"))
            vm.toggleApp(pkg("reddit"))
            vm.toggleApp(pkg("x"))
            vm.events.test {
                vm.next()
                assertEquals(WizardEvent.PickAtLeastOneApp, awaitItem())
            }
            assertTrue(blocks.observeByTarget(BlockTarget.ThisPhone).first().isEmpty())
        }

    @Test
    fun aFailedSaveKeepsTheWizardOpenAndAllowsARetry() =
        runTest {
            val vm = viewModel(failingSave = true)
            vm.toRules(BlockType.NOW)
            vm.events.test {
                vm.next()
                assertEquals(WizardEvent.SaveFailed, awaitItem())
            }
            assertEquals(false, vm.state.value.saving)
            assertEquals(WIZARD_STEP_RULES, vm.state.value.step)
        }

    @Test
    fun editingAChildBlockKeepsItsStoredSwitchAndMovingItRemovesTheOldCopy() =
        runTest {
            devices.devices.value = listOf(device("d1"), device("d2"))
            blocks.upsert(limitBlock(id = "b2", target = BlockTarget.Device("d1")))
            val stay = viewModel(SavedStateHandle(mapOf("blockId" to "b2", "target" to "d1")))
            stay.events.test {
                stay.next()
                assertTrue(awaitItem() is WizardEvent.Saved)
            }
            assertEquals(listOf(true), deviceRepo.preservedEnabled)
            assertTrue(deviceRepo.removed.isEmpty())

            val move = viewModel(SavedStateHandle(mapOf("blockId" to "b2", "target" to "d1")))
            move.selectTarget(BlockTarget.Device("d2"))
            move.events.test {
                move.next()
                assertTrue(awaitItem() is WizardEvent.Saved)
            }
            assertEquals(listOf("d1"), deviceRepo.removed.map { it.first.deviceId })
            assertEquals(
                "d2",
                deviceRepo.pushed
                    .last()
                    .first.deviceId,
            )
            assertEquals(listOf(true, false), deviceRepo.preservedEnabled)
        }

    @Test
    fun aBlockTooLargeForTheChildPhoneFailsTheSaveAndSendsNothing() =
        runTest {
            devices.devices.value = listOf(device())
            val many = (1..301).map { TargetApp("com.example.app$it", "App $it", 0) }
            val vm = viewModel(SavedStateHandle(mapOf("target" to "d1")), apps = many)
            many.forEach { vm.toggleApp(it.pkg) }
            vm.toRules(BlockType.NOW)
            vm.events.test {
                vm.next()
                assertEquals(WizardEvent.SaveFailed, awaitItem())
            }
            assertTrue(deviceRepo.pushed.isEmpty())
            assertTrue(blocks.observeByTarget(BlockTarget.Device("d1")).first().isEmpty())
        }
}

private class FailingBlocks : com.dculus.vesper.core.data.repository.BlockRepository by FakeBlockRepository() {
    override suspend fun upsert(block: com.dculus.vesper.core.model.Block): Unit = error("disk full")
}
