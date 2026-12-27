package com.dculus.vesper.feature.block

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.dculus.vesper.core.model.AppCategory
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.Strictness
import com.dculus.vesper.core.sync.FakeDeviceBlocksRepository
import com.dculus.vesper.core.testing.FakeBlockRepository
import com.dculus.vesper.core.testing.FakeLinkedDevicesRepository
import com.dculus.vesper.core.testing.FakePermissionsRepository
import com.dculus.vesper.core.testing.FakeSettingsRepository
import com.dculus.vesper.core.testing.MainDispatcherRule
import com.dculus.vesper.core.testing.TestClock
import com.dculus.vesper.core.testing.testStrictGate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

internal class FakeTargetApps(
    initial: List<TargetApp>,
) : TargetAppsProvider {
    val apps = MutableStateFlow(initial)

    override fun apps(target: BlockTarget): Flow<List<TargetApp>> = apps
}

internal fun defaultApps() =
    listOf(
        TargetApp(pkg("instagram"), "Instagram", 83),
        TargetApp(pkg("youtube"), "YouTube", 0),
        TargetApp(pkg("reddit"), "Reddit", 12),
        TargetApp(pkg("x"), "X", 5),
        TargetApp(pkg("chrome"), "Chrome", 40),
    )

@OptIn(ExperimentalCoroutinesApi::class)
class WizardViewModelTest {
    @get:Rule
    val main = MainDispatcherRule(UnconfinedTestDispatcher())

    private val apps = FakeTargetApps(defaultApps())
    private val devices = FakeLinkedDevicesRepository()
    private val settings = FakeSettingsRepository()
    private val blocks = FakeBlockRepository()
    private val deviceRepo = FakeDeviceBlocksRepository()
    private val clock = TestClock()
    private val permissions = FakePermissionsRepository()

    private fun viewModel(
        target: String? = null,
        prefill: String? = null,
    ): WizardViewModel {
        val handle = SavedStateHandle()
        target?.let { handle["target"] = it }
        prefill?.let { handle["prefill"] = it }
        return WizardViewModel(
            handle,
            apps,
            devices,
            blocks,
            noDeviceBlocks(deviceRepo),
            clock,
            testStrictGate(),
            permissions,
        )
    }

    @Test
    fun defaultsMatchThePrototypeOpenWizard() {
        val s = viewModel().state.value
        assertTrue(s.ready)
        assertEquals(WIZARD_STEP_TYPE, s.step)
        assertEquals(BlockType.LIMIT, s.draft.type)
        assertEquals(setOf(pkg("instagram"), pkg("youtube")), s.draft.apps)
        assertEquals(30, s.draft.mins)
        assertEquals(DaysOfWeek.WEEKDAYS, s.draft.days)
        assertEquals(BlockTarget.ThisPhone, s.draft.target)
    }

    @Test
    fun defaultAppsThatAreNotInstalledAreDropped() {
        apps.apps.value = defaultApps().filter { it.pkg != pkg("youtube") }
        assertEquals(
            setOf(pkg("instagram")),
            viewModel()
                .state.value.draft.apps,
        )
    }

    @Test
    fun routeTargetBecomesTheDraftTarget() {
        assertEquals(
            BlockTarget.Device("d1"),
            viewModel(target = "d1")
                .state.value.draft.target,
        )
    }

    @Test
    fun templatePrefillFillsTheDraftAndOpensTheRulesStep() {
        val s = viewModel(prefill = "mindful_scrolling").state.value
        assertEquals(WIZARD_STEP_RULES, s.step)
        assertEquals(BlockType.CYCLE, s.draft.type)
        assertEquals(10, s.draft.use)
        assertEquals(30, s.draft.rest)
        assertEquals(setOf(pkg("instagram"), pkg("youtube"), pkg("reddit")), s.draft.apps)
    }

    @Test
    fun examModeOpensTheRulesStepWithItsCategoriesAndStrictness() {
        val s = viewModel(prefill = "exam_mode").state.value
        assertEquals(WIZARD_STEP_RULES, s.step)
        assertEquals(setOf(AppCategory.SOCIAL, AppCategory.GAMES), s.draft.categories)
        assertEquals(Strictness.WAIT, s.draft.strictness)
        assertTrue(s.hasSelection)
    }

    @Test
    fun examModeIsNotPrefilledForAChildPhone() {
        val s = viewModel(target = "d1", prefill = "exam_mode").state.value
        assertEquals(WIZARD_STEP_TYPE, s.step)
        assertTrue(s.draft.categories.isEmpty())
        assertEquals(Strictness.OFF, s.draft.strictness)
    }

    @Test
    fun examModeGetsItsCategoriesBackOnThisPhone() {
        devices.devices.value = listOf(device())
        val vm = viewModel(prefill = "exam_mode")
        vm.selectTarget(BlockTarget.Device("d1"))
        assertTrue(
            vm.state.value.draft.categories
                .isEmpty(),
        )
        vm.selectTarget(BlockTarget.ThisPhone)
        assertEquals(setOf(AppCategory.SOCIAL, AppCategory.GAMES), vm.state.value.draft.categories)
    }

    @Test
    fun templateWithNoInstalledAppsOpensTheAppPicker() {
        apps.apps.value = listOf(TargetApp(pkg("chrome"), "Chrome", 0))
        val s = viewModel(prefill = "social_limit").state.value
        assertEquals(WIZARD_STEP_APPS, s.step)
        assertTrue(s.draft.apps.isEmpty())
    }

    @Test
    fun unknownPrefillIsIgnored() {
        val s = viewModel(prefill = "nope").state.value
        assertEquals(WIZARD_STEP_TYPE, s.step)
        assertEquals(BlockType.LIMIT, s.draft.type)
    }

    @Test
    fun pickingATypeOnlySelectsItAndContinueGoesToTheApps() {
        val vm = viewModel()
        vm.pickType(BlockType.SCHEDULE)
        assertEquals(BlockType.SCHEDULE, vm.state.value.draft.type)
        assertEquals(WIZARD_STEP_TYPE, vm.state.value.step)
        vm.next()
        assertEquals(WIZARD_STEP_APPS, vm.state.value.step)
    }

    @Test
    fun theTargetTagSwitchesPhoneOrToastsWhenNoneIsLinked() =
        kotlinx.coroutines.test.runTest {
            val vm = viewModel()
            vm.events.test {
                vm.flipTarget()
                assertEquals(WizardEvent.NoLinkedPhone, awaitItem())
            }
            devices.devices.value = listOf(device())
            val linked = viewModel()
            linked.flipTarget()
            assertEquals(BlockTarget.Device("d1"), linked.state.value.draft.target)
            linked.flipTarget()
            assertEquals(BlockTarget.ThisPhone, linked.state.value.draft.target)
        }

    @Test
    fun aChildsPhoneHasNoPause() =
        kotlinx.coroutines.test.runTest {
            devices.devices.value = listOf(device())
            val vm = viewModel()
            vm.pickType(BlockType.PAUSE)
            vm.next()
            vm.flipTarget()
            // Back to choosing a type, and the pause cannot be picked again there.
            assertEquals(BlockType.LIMIT, vm.state.value.draft.type)
            assertEquals(WIZARD_STEP_TYPE, vm.state.value.step)
            vm.pickType(BlockType.PAUSE)
            assertEquals(BlockType.LIMIT, vm.state.value.draft.type)
        }

    @Test
    fun togglingAppsAddsAndRemovesThem() {
        val vm = viewModel()
        vm.toggleApp(pkg("reddit"))
        assertEquals(3, vm.state.value.selectedCount)
        vm.toggleApp(pkg("instagram"))
        assertEquals(setOf(pkg("youtube"), pkg("reddit")), vm.state.value.draft.apps)
    }

    private fun categorised() =
        listOf(
            TargetApp(pkg("instagram"), "Instagram", 0, AppCategory.SOCIAL),
            TargetApp(pkg("reddit"), "Reddit", 0, AppCategory.SOCIAL),
            TargetApp(pkg("chrome"), "Chrome", 0),
        )

    @Test
    fun aCategoryCoversItsAppsAndTheyCannotBeUnticked() =
        kotlinx.coroutines.test.runTest {
            apps.apps.value = categorised()
            val vm = viewModel()
            vm.toggleCategory(AppCategory.SOCIAL)
            assertEquals(setOf(pkg("instagram"), pkg("reddit")), vm.state.value.coveredApps)
            assertEquals(2, vm.state.value.selectedCount)
            vm.events.test {
                vm.toggleApp(pkg("reddit"))
                assertEquals(WizardEvent.CoveredByCategory(AppCategory.SOCIAL, "Reddit"), awaitItem())
            }
            assertEquals(setOf(pkg("instagram")), vm.state.value.draft.apps)

            vm.toggleCategory(AppCategory.SOCIAL)
            assertTrue(
                vm.state.value.coveredApps
                    .isEmpty(),
            )
            assertEquals(1, vm.state.value.selectedCount)
        }

    @Test
    fun aCategoryWithNoAppsYetCanBeSavedAlone() =
        kotlinx.coroutines.test.runTest {
            apps.apps.value = listOf(TargetApp(pkg("chrome"), "Chrome", 0))
            val vm = viewModel()
            vm.next()
            vm.toggleCategory(AppCategory.GAMES)
            assertTrue(vm.state.value.hasSelection)
            vm.next()
            assertEquals(WIZARD_STEP_RULES, vm.state.value.step)
            vm.next()
            val saved = blocks.observeByTarget(BlockTarget.ThisPhone).first().single()
            assertEquals(setOf(AppCategory.GAMES), saved.categories)
            assertTrue(saved.apps.isEmpty())
        }

    @Test
    fun aChildsPhoneGetsNoCategories() =
        kotlinx.coroutines.test.runTest {
            devices.devices.value = listOf(device())
            apps.apps.value = categorised()
            val vm = viewModel()
            vm.toggleCategory(AppCategory.SOCIAL)
            vm.flipTarget()
            assertTrue(
                vm.state.value.draft.categories
                    .isEmpty(),
            )
            vm.toggleCategory(AppCategory.SOCIAL)
            assertTrue(
                vm.state.value.draft.categories
                    .isEmpty(),
            )
            assertTrue(
                vm.state.value.coveredApps
                    .isEmpty(),
            )
        }

    @Test
    fun continueAdvancesStepByStepAndStopsAtTheRules() {
        val vm = viewModel()
        vm.next()
        assertEquals(WIZARD_STEP_APPS, vm.state.value.step)
        vm.next()
        assertEquals(WIZARD_STEP_RULES, vm.state.value.step)
        vm.next()
        assertEquals(WIZARD_STEP_RULES, vm.state.value.step)
    }

    @Test
    fun continuingWithNoAppsShowsTheToastAndStays() =
        kotlinx.coroutines.test.runTest {
            val vm = viewModel()
            vm.pickType(BlockType.LIMIT)
            vm.next()
            vm.toggleApp(pkg("instagram"))
            vm.toggleApp(pkg("youtube"))
            vm.events.test {
                vm.next()
                assertEquals(WizardEvent.PickAtLeastOneApp, awaitItem())
            }
            assertEquals(WIZARD_STEP_APPS, vm.state.value.step)
        }

    @Test
    fun backGoesToThePreviousStepThenCloses() =
        kotlinx.coroutines.test.runTest {
            val vm = viewModel(prefill = "bedtime")
            assertEquals(WIZARD_STEP_RULES, vm.state.value.step)
            vm.back()
            assertEquals(WIZARD_STEP_APPS, vm.state.value.step)
            vm.back()
            assertEquals(WIZARD_STEP_TYPE, vm.state.value.step)
            vm.events.test {
                vm.back()
                assertEquals(WizardEvent.Close, awaitItem())
            }
        }

    @Test
    fun linkedDevicesAreListedAndEnabled() {
        devices.devices.value = listOf(device())
        val targets = viewModel().state.value.targets
        assertEquals(listOf(BlockTarget.ThisPhone, BlockTarget.Device("d1")), targets.map { it.target })
        assertEquals(listOf(true, true), targets.map { it.enabled })
    }

    @Test
    fun appListUpdatesKeepTheSelection() {
        val vm = viewModel()
        vm.toggleApp(pkg("reddit"))
        apps.apps.value = defaultApps() + TargetApp("com.example.new", "New", 1)
        assertEquals(6, vm.state.value.apps.size)
        assertFalse(pkg("reddit") !in vm.state.value.draft.apps)
    }

    @Test
    fun uninstalledAppsLeaveTheSelection() {
        val vm = viewModel()
        apps.apps.value = defaultApps().filter { it.pkg != pkg("youtube") }
        assertEquals(setOf(pkg("instagram")), vm.state.value.draft.apps)
    }

    @Test
    fun enabledPillRetargetsTheDraftAndDisabledOnesAreIgnored() {
        devices.devices.value = listOf(device())
        val vm = viewModel(target = "d1")
        vm.selectTarget(BlockTarget.Device("d1"))
        assertEquals(BlockTarget.Device("d1"), vm.state.value.draft.target)
        vm.selectTarget(BlockTarget.ThisPhone)
        assertEquals(BlockTarget.ThisPhone, vm.state.value.draft.target)
        assertEquals(setOf(pkg("instagram"), pkg("youtube")), vm.state.value.draft.apps)
    }

    @Test
    fun savingForAChildPhoneSendsTheBlockToItAndKeepsTheLocalCopy() =
        kotlinx.coroutines.test.runTest {
            devices.devices.value = listOf(device())
            val vm = viewModel(target = "d1")
            vm.events.test {
                vm.pickType(BlockType.NOW)
                vm.next()
                vm.next()
                vm.next()
                vm.next()
                assertTrue(awaitItem() is WizardEvent.Saved)
            }
            val (target, sent) = deviceRepo.pushed.single()
            assertEquals("d1", target.deviceId)
            assertEquals(BlockTarget.Device("d1"), sent.target)
            assertEquals(sent, blocks.get(sent.id))
        }

    @Test
    fun savingForThisPhoneSendsNothing() =
        kotlinx.coroutines.test.runTest {
            val vm = viewModel()
            vm.events.test {
                vm.next()
                vm.next()
                vm.next()
                assertTrue(awaitItem() is WizardEvent.Saved)
            }
            assertTrue(deviceRepo.pushed.isEmpty())
        }

    @Test
    fun continueIsIgnoredWhileLoading() {
        val pending = MutableSharedFlow<List<TargetApp>>()
        val loading =
            object : TargetAppsProvider {
                override fun apps(target: BlockTarget): Flow<List<TargetApp>> = pending
            }
        val vm =
            WizardViewModel(
                SavedStateHandle(),
                loading,
                devices,
                blocks,
                noDeviceBlocks(deviceRepo),
                clock,
                testStrictGate(),
                FakePermissionsRepository(),
            )
        assertFalse(vm.state.value.ready)
        vm.next()
        assertEquals(WIZARD_STEP_TYPE, vm.state.value.step)
    }

    @Test
    fun retargetingATemplateKeepsItsAppsTypeAndStep() {
        devices.devices.value = listOf(device())
        val perTarget =
            object : TargetAppsProvider {
                override fun apps(target: BlockTarget): Flow<List<TargetApp>> =
                    MutableStateFlow(if (target == BlockTarget.ThisPhone) defaultApps() else emptyList())
            }
        val handle = SavedStateHandle(mapOf("target" to "d1", "prefill" to "social_limit"))
        val vm =
            WizardViewModel(
                handle,
                perTarget,
                devices,
                blocks,
                noDeviceBlocks(deviceRepo),
                clock,
                testStrictGate(),
                FakePermissionsRepository(),
            )
        assertEquals(WIZARD_STEP_APPS, vm.state.value.step)
        vm.pickType(BlockType.NOW)
        vm.next()
        vm.selectTarget(BlockTarget.ThisPhone)
        assertEquals(BlockType.NOW, vm.state.value.draft.type)
        assertEquals(WIZARD_STEP_APPS, vm.state.value.step)
        assertEquals(setOf(pkg("instagram"), pkg("reddit"), pkg("x")), vm.state.value.draft.apps)
        assertEquals(BlockTarget.ThisPhone, vm.state.value.draft.target)
    }

    /** Saves the default block (or the one being edited) and returns the event. */
    private suspend fun saved(vm: WizardViewModel): WizardEvent.Saved {
        var saved: WizardEvent.Saved? = null
        vm.events.test {
            while (vm.state.value.step < WIZARD_STEP_RULES) vm.next()
            vm.next()
            saved = awaitItem() as WizardEvent.Saved
        }
        return checkNotNull(saved)
    }

    @Test
    fun aBlockThatCanBeEnforcedNeedsNoSetup() =
        kotlinx.coroutines.test.runTest {
            assertFalse(saved(viewModel()).needsSetup)
        }

    @Test
    fun aBlockNothingCanEnforceIsStillSavedAndAsksForSetup() =
        kotlinx.coroutines.test.runTest {
            permissions.revokeAll()
            val event = saved(viewModel())
            assertTrue(event.needsSetup)
            assertTrue(
                blocks
                    .observeByTarget(BlockTarget.ThisPhone)
                    .first()
                    .single()
                    .enabled,
            )
        }

    @Test
    fun aChildPhonesBlockNeedsNoSetupOnThisOne() =
        kotlinx.coroutines.test.runTest {
            permissions.revokeAll()
            devices.devices.value = listOf(device())
            assertFalse(saved(viewModel(target = "d1")).needsSetup)
        }

    @Test
    fun editingABlockNothingCanEnforceAsksForSetup() =
        kotlinx.coroutines.test.runTest {
            permissions.revokeAll()
            blocks.upsert(limitBlock())
            val handle = SavedStateHandle(mapOf("blockId" to "b2"))
            val vm =
                WizardViewModel(
                    handle,
                    apps,
                    devices,
                    blocks,
                    noDeviceBlocks(deviceRepo),
                    clock,
                    testStrictGate(),
                    permissions,
                )
            val event = saved(vm)
            assertTrue(event.edited)
            assertTrue(event.needsSetup)
        }

    @Test
    fun editingABlockThatIsOffAsksForNothing() =
        kotlinx.coroutines.test.runTest {
            permissions.revokeAll()
            blocks.upsert(limitBlock(enabled = false))
            val handle = SavedStateHandle(mapOf("blockId" to "b2"))
            val vm =
                WizardViewModel(
                    handle,
                    apps,
                    devices,
                    blocks,
                    noDeviceBlocks(deviceRepo),
                    clock,
                    testStrictGate(),
                    permissions,
                )
            assertFalse(saved(vm).needsSetup)
        }
}
