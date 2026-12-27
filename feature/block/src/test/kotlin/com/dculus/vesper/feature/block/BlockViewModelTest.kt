package com.dculus.vesper.feature.block

import app.cash.turbine.test
import com.dculus.vesper.core.data.repository.BlockRepository
import com.dculus.vesper.core.data.repository.LockedAppsRepository
import com.dculus.vesper.core.model.AppInfo
import com.dculus.vesper.core.model.Block
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.fallbackAppLabel
import com.dculus.vesper.core.sync.CommandRepository
import com.dculus.vesper.core.sync.CommandSender
import com.dculus.vesper.core.sync.Delivery
import com.dculus.vesper.core.sync.DeviceApp
import com.dculus.vesper.core.sync.DeviceBlocksRepository
import com.dculus.vesper.core.sync.DeviceTarget
import com.dculus.vesper.core.sync.FakeAuthRepository
import com.dculus.vesper.core.sync.FakeCommandRepository
import com.dculus.vesper.core.sync.FakeDeviceBlocksRepository
import com.dculus.vesper.core.sync.FakeRemoteDeviceRepository
import com.dculus.vesper.core.sync.ParentDeviceBlocks
import com.dculus.vesper.core.sync.RemoteCommand
import com.dculus.vesper.core.sync.RemoteDeviceRepository
import com.dculus.vesper.core.sync.UsageAppEntry
import com.dculus.vesper.core.sync.UsageSummary
import com.dculus.vesper.core.testing.FakeBlockRepository
import com.dculus.vesper.core.testing.FakeBreakRepository
import com.dculus.vesper.core.testing.FakeLinkedDevicesRepository
import com.dculus.vesper.core.testing.FakeLockedAppsRepository
import com.dculus.vesper.core.testing.FakePermissionsRepository
import com.dculus.vesper.core.testing.FakeSettingsRepository
import com.dculus.vesper.core.testing.MainDispatcherRule
import com.dculus.vesper.core.testing.TestClock
import com.dculus.vesper.core.testing.testStrictGate
import com.dculus.vesper.core.usage.AppUsageStat
import com.dculus.vesper.core.usage.DayUsageStats
import com.dculus.vesper.core.usage.InstalledAppsRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

private class FakeInstalledApps(
    initial: List<AppInfo>,
) : InstalledAppsRepository {
    val apps = MutableStateFlow(initial)

    override fun observeLaunchableApps(): Flow<List<AppInfo>> = apps
}

/** Keeps each command's rejection callback, so a test can have the server refuse it later. */
private class RejectableCommands(
    val inner: FakeCommandRepository = FakeCommandRepository(),
) : CommandRepository by inner {
    val rejections = mutableListOf<() -> Unit>()
    val targets = mutableListOf<DeviceTarget>()

    override fun send(
        target: DeviceTarget,
        command: RemoteCommand,
        onRejected: () -> Unit,
    ): String {
        rejections += onRejected
        targets += target
        return inner.send(target, command)
    }
}

/** Locks per phone ([inner]'s for a phone not in [byDevice]); a set [gate] holds back reads started after it. */
private class PerPhoneRemote(
    val inner: FakeRemoteDeviceRepository = FakeRemoteDeviceRepository(),
) : RemoteDeviceRepository by inner {
    val byDevice = mutableMapOf<String, Set<String>>()
    var gate: CompletableDeferred<Unit>? = null

    override fun observeLocked(target: DeviceTarget): Flow<Set<String>> {
        val held = gate
        return flow {
            held?.await()
            emitAll(byDevice[target.deviceId]?.let { flowOf(it) } ?: inner.locked)
        }
    }
}

/** Keeps each push's rejection callback; [refusing] rejects during the call, [failing] makes it throw. */
private class RejectableDeviceBlocks(
    val inner: FakeDeviceBlocksRepository = FakeDeviceBlocksRepository(),
) : DeviceBlocksRepository by inner {
    val rejections = mutableListOf<() -> Unit>()
    var failing = false
    var refusing = false

    override fun push(
        target: DeviceTarget,
        block: Block,
        preserveEnabled: Boolean,
        onRejected: () -> Unit,
    ) {
        check(!failing) { "boom" }
        inner.push(target, block, preserveEnabled)
        rejections += onRejected
        if (refusing) onRejected()
    }
}

private class UnsavableBlocks(
    private val inner: FakeBlockRepository,
) : BlockRepository by inner {
    override suspend fun setEnabled(
        id: String,
        enabled: Boolean,
    ) = error("disk full")
}

private class UnsavableLocks(
    private val inner: FakeLockedAppsRepository,
) : LockedAppsRepository by inner {
    override suspend fun lock(
        pkg: String,
        target: BlockTarget,
    ) = error("disk full")
}

@OptIn(ExperimentalCoroutinesApi::class)
class BlockViewModelTest {
    @get:Rule
    val main = MainDispatcherRule(UnconfinedTestDispatcher())

    private val blocks = FakeBlockRepository()
    private val devices = FakeLinkedDevicesRepository()
    private val settings = FakeSettingsRepository()
    private val locked = FakeLockedAppsRepository()
    private val usage = FakeUsageRepository()
    private val permissions = FakePermissionsRepository()
    private val breaks = FakeBreakRepository()
    private val installed =
        FakeInstalledApps(
            listOf(
                AppInfo(pkg("instagram"), "Instagram"),
                AppInfo(pkg("youtube"), "YouTube"),
                AppInfo(pkg("chrome"), "Chrome"),
            ),
        )

    private fun TestScope.viewModel(
        repository: BlockRepository = blocks,
        lockRepository: LockedAppsRepository = locked,
    ): BlockViewModel {
        val vm =
            BlockViewModel(
                repository,
                devices,
                installed,
                settings,
                lockRepository,
                usage,
                noDeviceBlocks(),
                noChildPhone(),
                testStrictGate(),
                permissions,
                breaks,
                TestClock(),
            )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
        return vm
    }

    @Test
    fun startsOnThisPhoneWithItsBlocksAndActiveCount() =
        runTest {
            blocks.upsert(cycleBlock())
            blocks.upsert(scheduleBlock(enabled = false))
            val vm = viewModel()
            val s = vm.state.value
            assertEquals(BlockTarget.ThisPhone, s.selected)
            assertFalse(s.loading)
            assertEquals(listOf("b1", "b3"), s.blocks.map { it.block.id })
            assertEquals(1, s.targets.single().activeCount)
            assertEquals(listOf("Instagram", "YouTube"), s.blocks.first().appLabels)
        }

    @Test
    fun switchingTargetShowsThatDevicesBlocksAndCounts() =
        runTest {
            val kid = BlockTarget.Device("d1")
            devices.devices.value = listOf(device())
            blocks.upsert(cycleBlock())
            blocks.upsert(limitBlock(id = "k1", target = kid))
            blocks.upsert(limitBlock(id = "k2", target = kid, enabled = false))
            val vm = viewModel()

            assertEquals(
                listOf(BlockTarget.ThisPhone, kid),
                vm.state.value.targets
                    .map { it.target },
            )
            assertEquals(
                listOf(1, 1),
                vm.state.value.targets
                    .map { it.activeCount },
            )

            vm.selectTarget(kid)
            val s = vm.state.value
            assertEquals(kid, s.selected)
            assertEquals(listOf("k1", "k2"), s.blocks.map { it.block.id })
            assertEquals("Aarav's phone", s.selectedTarget.device?.name)

            vm.selectTarget(BlockTarget.ThisPhone)
            assertEquals(
                listOf("b1"),
                vm.state.value.blocks
                    .map { it.block.id },
            )
        }

    @Test
    fun selectedDeviceThatGetsUnlinkedFallsBackToThisPhone() =
        runTest {
            devices.devices.value = listOf(device())
            val vm = viewModel()
            vm.selectTarget(BlockTarget.Device("d1"))
            assertEquals(BlockTarget.Device("d1"), vm.state.value.selected)

            devices.devices.value = emptyList()
            assertEquals(BlockTarget.ThisPhone, vm.state.value.selected)

            devices.devices.value = listOf(device())
            assertEquals(BlockTarget.ThisPhone, vm.state.value.selected)
        }

    @Test
    fun newBlockOpensTheWizardForTheSelectedTarget() =
        runTest {
            devices.devices.value = listOf(device())
            val vm = viewModel()
            vm.events.test {
                vm.newBlock()
                assertEquals(BlockEvent.OpenWizard(target = null, prefill = null), awaitItem())
                vm.selectTarget(BlockTarget.Device("d1"))
                vm.newBlock()
                assertEquals(BlockEvent.OpenWizard(target = "d1", prefill = null), awaitItem())
            }
        }

    @Test
    fun templateOpensTheWizardWithItsIdForTheSelectedTarget() =
        runTest {
            devices.devices.value = listOf(device())
            val vm = viewModel()
            vm.selectTarget(BlockTarget.Device("d1"))
            vm.events.test {
                vm.useTemplate(BlockTemplate.BEDTIME)
                assertEquals(BlockEvent.OpenWizard(target = "d1", prefill = "bedtime"), awaitItem())
            }
        }

    @Test
    fun templatePrefillUsesTheChildsAppsAndTheSelectedTarget() =
        runTest {
            with(Child()) {
                deviceRepo.apps.value =
                    listOf(AppInfo(pkg("instagram"), "Instagram"), AppInfo(pkg("youtube"), "YouTube"))
                val vm = childViewModel()
                val p = vm.templatePrefill(BlockTemplate.MINDFUL_SCROLLING)
                assertEquals(BlockTarget.Device("d1"), p.draft.target)
                assertEquals(setOf(pkg("instagram"), pkg("youtube")), p.draft.apps)
                assertEquals(WIZARD_STEP_RULES, p.startStep)

                deviceRepo.apps.value = listOf(AppInfo(pkg("chrome"), "Chrome"))
                val none = vm.templatePrefill(BlockTemplate.MINDFUL_SCROLLING)
                assertTrue(none.draft.apps.isEmpty())
                assertEquals(WIZARD_STEP_APPS, none.startStep)
            }
        }

    @Test
    fun togglingABlockPersists() =
        runTest {
            blocks.upsert(cycleBlock())
            val vm = viewModel()
            vm.setBlockEnabled("b1", false)
            assertFalse(blocks.get("b1")!!.enabled)
            assertEquals(
                0,
                vm.state.value.targets
                    .single()
                    .activeCount,
            )
        }

    @Test
    fun tabSwitches() =
        runTest {
            val vm = viewModel()
            vm.selectTab(BlockTab.ALL_APPS)
            assertEquals(BlockTab.ALL_APPS, vm.state.value.tab)
        }

    @Test
    fun fallbackLabelsForUninstalledApps() {
        assertEquals("Instagram", fallbackAppLabel(pkg("instagram")))
        assertEquals("X", fallbackAppLabel(pkg("x")))
        assertEquals("Foo", fallbackAppLabel("com.example.foo"))
    }

    @Test
    fun allAppsListsLaunchableAppsAZWithTodayUsageAndLockState() =
        runTest {
            usage.today.value =
                usage.today.value.copy(
                    apps = listOf(AppUsageStat(pkg("instagram"), 83 * 60_000L, opens = 12, firstAfterUnlock = 0)),
                )
            val vm = viewModel()
            assertEquals(
                listOf("Chrome", "Instagram", "YouTube"),
                vm.state.value.apps
                    .map { it.label },
            )
            val ig =
                vm.state.value.apps
                    .single { it.pkg == pkg("instagram") }
            assertEquals(83, ig.mins)
            assertEquals(12, ig.opens)
            assertFalse(ig.locked)
            assertEquals(
                0,
                vm.state.value.apps
                    .single { it.pkg == pkg("chrome") }
                    .opens,
            )
        }

    @Test
    fun lockingAndUnlockingAnAppWritesAndRemovesTheLockedApp() =
        runTest {
            val vm = viewModel()
            vm.toggleAppLock(pkg("instagram"))
            assertEquals(listOf(pkg("instagram")), locked.observeAll().first().map { it.pkg })
            assertTrue(
                vm.state.value.apps
                    .single { it.pkg == pkg("instagram") }
                    .locked,
            )
            vm.toggleAppLock(pkg("instagram"))
            assertTrue(locked.observeAll().first().isEmpty())
            assertFalse(
                vm.state.value.apps
                    .single { it.pkg == pkg("instagram") }
                    .locked,
            )
        }

    @Test
    fun quickRepeatedTapsAlternateLockAndUnlock() =
        runTest {
            val vm = viewModel()
            repeat(3) { vm.toggleAppLock(pkg("instagram")) }
            assertEquals(listOf(pkg("instagram")), locked.observeAll().first().map { it.pkg })
            vm.toggleAppLock(pkg("instagram"))
            assertTrue(locked.observeAll().first().isEmpty())
        }

    @Test
    fun lockOnAChildPhoneDoesNotShowOnThisPhone() =
        runTest {
            devices.devices.value = listOf(device())
            locked.lock(pkg("instagram"), BlockTarget.Device("d1"))
            val vm = viewModel()
            assertFalse(
                vm.state.value.apps
                    .single { it.pkg == pkg("instagram") }
                    .locked,
            )
            vm.selectTarget(BlockTarget.Device("d1"))
            assertTrue(
                vm.state.value.apps
                    .isEmpty(),
            )
        }

    /** A signed-in parent with one linked child phone "d1" that reported Instagram and a game. */
    private inner class Child {
        val auth = FakeAuthRepository().also { runBlocking { it.signInWithEmail("p@example.com", "pw") } }
        val deviceRepo = FakeDeviceBlocksRepository()
        val phones = PerPhoneRemote()
        val remote = phones.inner
        val sends = RejectableCommands()
        val commands = sends.inner
        val pushes = RejectableDeviceBlocks(deviceRepo)
        val clock = TestClock()

        init {
            devices.devices.value = listOf(device())
            deviceRepo.apps.value =
                listOf(AppInfo(pkg("instagram"), "Insta (kid)"), AppInfo("com.kid.game", "Kid Game"))
            remote.usage.value =
                UsageSummary(
                    LocalDate.ofInstant(clock.instant(), clock.zone).toString(),
                    42,
                    listOf(UsageAppEntry("com.kid.game", "Kid Game", mins = 42, opens = 3)),
                )
        }

        fun TestScope.childViewModel(repository: BlockRepository = blocks): BlockViewModel {
            val vm =
                BlockViewModel(
                    repository,
                    devices,
                    installed,
                    settings,
                    locked,
                    usage,
                    ParentDeviceBlocks(auth, pushes),
                    ChildPhone(auth, phones, CommandSender(sends), devices, clock),
                    testStrictGate(),
                    FakePermissionsRepository(),
                    FakeBreakRepository(),
                    TestClock(),
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
            vm.selectTarget(BlockTarget.Device("d1"))
            return vm
        }
    }

    @Test
    fun childAppsShowTheChildsUsageAndLabels() =
        runTest {
            with(Child()) {
                val kidBlock = cycleBlock(id = "kid", target = BlockTarget.Device("d1"))
                blocks.upsert(kidBlock.copy(apps = setOf("com.kid.game")))
                val s = childViewModel().state.value
                assertEquals(listOf("Insta (kid)", "Kid Game"), s.apps.map { it.label })
                assertEquals(42, s.apps.single { it.pkg == "com.kid.game" }.mins)
                assertEquals(3, s.apps.single { it.pkg == "com.kid.game" }.opens)
                assertEquals(0, s.apps.single { it.pkg == pkg("instagram") }.mins)
                assertEquals(listOf("Kid Game"), s.blocks.single().appLabels)
                assertEquals(setOf(pkg("instagram"), "com.kid.game"), s.installedPackages)
            }
        }

    @Test
    fun childLockedAppMissingFromItsAppsStillGetsARowThatUnlocks() =
        runTest {
            with(Child()) {
                remote.locked.value = setOf("com.ghost.app")
                val vm = childViewModel()
                val row =
                    vm.state.value.apps
                        .single { it.pkg == "com.ghost.app" }
                assertTrue(row.locked)
                assertEquals(0, row.mins)
                assertFalse("com.ghost.app" in vm.state.value.installedPackages)
                vm.toggleAppLock("com.ghost.app")
                assertEquals(listOf("UNBLOCK_APP"), commands.sent.map { it.type })
                assertEquals("com.ghost.app", commands.sent.single().payload["pkg"])
            }
        }

    @Test
    fun childUsageFromAnotherDayIsNotShownAsToday() =
        runTest {
            with(Child()) {
                remote.usage.value = remote.usage.value!!.copy(date = "2020-01-01")
                assertEquals(
                    0,
                    childViewModel()
                        .state.value.apps
                        .single { it.pkg == "com.kid.game" }
                        .mins,
                )
            }
        }

    @Test
    fun childUsageIsMatchedToTheChildsOwnDayNotTheParents() =
        runTest {
            with(Child()) {
                // 20:00 UTC on the 17th is already 01:00 on the 18th for a phone at UTC+5.
                clock.set(Instant.parse("2026-10-17T20:00:00Z"))
                devices.devices.value = listOf(device().copy(utcOffsetMins = 300))
                remote.usage.value = remote.usage.value!!.copy(date = "2026-10-18")
                val vm = childViewModel()
                assertEquals(
                    42,
                    vm.state.value.apps
                        .single { it.pkg == "com.kid.game" }
                        .mins,
                )
                // The parent's own date no longer matches the child's today.
                remote.usage.value = remote.usage.value!!.copy(date = "2026-10-17")
                assertEquals(
                    0,
                    vm.state.value.apps
                        .single { it.pkg == "com.kid.game" }
                        .mins,
                )
            }
        }

    @Test
    fun childLockStateComesFromTheChildAndTogglingSendsACommand() =
        runTest {
            with(Child()) {
                remote.locked.value = setOf("com.kid.game")
                val vm = childViewModel()
                assertTrue(
                    vm.state.value.apps
                        .single { it.pkg == "com.kid.game" }
                        .locked,
                )
                assertFalse(
                    vm.state.value.apps
                        .single { it.pkg == pkg("instagram") }
                        .locked,
                )
                vm.toggleAppLock(pkg("instagram"))
                assertEquals(listOf("BLOCK_APP"), commands.sent.map { it.type })
                assertEquals(pkg("instagram"), commands.sent.single().payload["pkg"])
                // A second quick tap, before the child reports back, undoes the first.
                vm.toggleAppLock(pkg("instagram"))
                assertEquals(listOf("BLOCK_APP", "UNBLOCK_APP"), commands.sent.map { it.type })
                // Toggling an app the child already has locked unlocks it.
                vm.toggleAppLock("com.kid.game")
                assertEquals(listOf("BLOCK_APP", "UNBLOCK_APP", "UNBLOCK_APP"), commands.sent.map { it.type })
                assertEquals("com.kid.game", commands.sent.last().payload["pkg"])
                // Nothing is kept as a lock on this phone.
                assertTrue(locked.observeAll().first().isEmpty())
            }
        }

    private val kid = BlockTarget.Device("d1")

    private fun BlockViewModel.isLocked(app: String) =
        state.value.apps
            .single { it.pkg == app }
            .locked

    private suspend fun seedKidBlock() = blocks.upsert(cycleBlock(id = "kid", target = kid))

    private suspend fun kidBlockEnabled() = blocks.get("kid")!!.enabled

    @Test
    fun aLockThatCannotBeSentSaysThePhoneWasNotReached() =
        runTest {
            with(Child()) {
                val vm = childViewModel()
                auth.signOut()
                vm.events.test {
                    vm.toggleAppLock(pkg("instagram"))
                    assertEquals(BlockEvent.ChildUnreachable("Aarav's phone"), awaitItem())
                }
                assertTrue(commands.sent.isEmpty())
            }
        }

    @Test
    fun aLockRejectedLaterIsShownAndTheNextTapSendsTheSameAgain() =
        runTest {
            with(Child()) {
                val vm = childViewModel()
                vm.events.test {
                    vm.toggleAppLock(pkg("instagram"))
                    expectNoEvents()
                    sends.rejections.single()()
                    assertEquals(BlockEvent.ChildUnreachable("Aarav's phone"), awaitItem())
                }
                assertFalse(vm.isLocked(pkg("instagram")))
                vm.toggleAppLock(pkg("instagram"))
                assertEquals(listOf("BLOCK_APP", "BLOCK_APP"), commands.sent.map { it.type })
            }
        }

    @Test
    fun anUnansweredLockSaysItAppliesLaterAndIsNotAFailure() =
        runTest {
            with(Child()) {
                val vm = childViewModel()
                vm.events.test {
                    vm.toggleAppLock(pkg("instagram"))
                    advanceTimeBy(Delivery.OFFLINE_AFTER_MILLIS + 1)
                    assertEquals(BlockEvent.ChildOffline("Aarav's phone"), awaitItem())
                    expectNoEvents()
                }
            }
        }

    @Test
    fun aLockTheChildLaterReportsDoesNotSurviveAReversal() =
        runTest {
            with(Child()) {
                val vm = childViewModel()
                vm.toggleAppLock(pkg("instagram"))
                // The child applies it, then it is unlocked elsewhere.
                remote.locked.value = setOf(pkg("instagram"))
                remote.locked.value = emptySet()
                vm.toggleAppLock(pkg("instagram"))
                assertEquals(listOf("BLOCK_APP", "BLOCK_APP"), commands.sent.map { it.type })
            }
        }

    @Test
    fun aTapQueuedAcrossATargetSwitchUsesTheStateOfTheTappedPhone() =
        runTest {
            with(Child()) {
                devices.devices.value = listOf(device(), device(id = "d2", name = "Mia's phone"))
                phones.byDevice["d1"] = setOf("com.kid.game")
                phones.byDevice["d2"] = emptySet()
                val vm = childViewModel()
                val gate = CompletableDeferred<Unit>()
                phones.gate = gate
                vm.toggleAppLock("com.kid.game")
                vm.toggleAppLock("com.kid.game")
                vm.selectTarget(BlockTarget.Device("d2"))
                phones.gate = null
                gate.complete(Unit)
                assertEquals(listOf("UNBLOCK_APP", "BLOCK_APP"), commands.sent.map { it.type })
                assertEquals(listOf("d1", "d1"), sends.targets.map { it.deviceId })
            }
        }

    @Test
    fun sentLocksDoNotOutliveAnUnlinkedPhone() =
        runTest {
            with(Child()) {
                val vm = childViewModel()
                vm.toggleAppLock(pkg("instagram"))
                devices.devices.value = emptyList()
                devices.devices.value = listOf(device())
                vm.selectTarget(kid)
                vm.toggleAppLock(pkg("instagram"))
                assertEquals(listOf("BLOCK_APP", "BLOCK_APP"), commands.sent.map { it.type })
            }
        }

    @Test
    fun aSwitchThatCannotBeSentIsShownAndKeptAsItWas() =
        runTest {
            with(Child()) {
                seedKidBlock()
                pushes.failing = true
                val vm = childViewModel()
                vm.events.test {
                    vm.setBlockEnabled("kid", false)
                    assertEquals(BlockEvent.ChildSwitchFailed("Aarav's phone"), awaitItem())
                }
                assertTrue(kidBlockEnabled())
            }
        }

    @Test
    fun aSwitchRejectedLaterIsShownAndReverted() =
        runTest {
            with(Child()) {
                seedKidBlock()
                val vm = childViewModel()
                vm.events.test {
                    vm.setBlockEnabled("kid", false)
                    assertFalse(kidBlockEnabled())
                    pushes.rejections.single()()
                    assertEquals(BlockEvent.ChildSwitchFailed("Aarav's phone"), awaitItem())
                }
                assertTrue(kidBlockEnabled())
            }
        }

    @Test
    fun aSwitchRefusedAtOnceEndsReverted() =
        runTest {
            with(Child()) {
                seedKidBlock()
                pushes.refusing = true
                val vm = childViewModel()
                vm.setBlockEnabled("kid", false)
                assertTrue(kidBlockEnabled())
            }
        }

    @Test
    fun rejectionOfAnOlderSwitchDoesNotUndoANewerOne() =
        runTest {
            with(Child()) {
                seedKidBlock()
                val vm = childViewModel()
                vm.setBlockEnabled("kid", false)
                vm.setBlockEnabled("kid", true)
                vm.setBlockEnabled("kid", false)
                pushes.rejections[0]()
                assertFalse(kidBlockEnabled())
            }
        }

    @Test
    fun whenEveryQueuedSwitchIsRejectedTheFirstStateReturns() =
        runTest {
            with(Child()) {
                seedKidBlock()
                val vm = childViewModel()
                vm.setBlockEnabled("kid", false)
                vm.setBlockEnabled("kid", true)
                pushes.rejections[0]()
                pushes.rejections[1]()
                assertTrue(kidBlockEnabled())
            }
        }

    @Test
    fun aLocalFailureAfterSendingASwitchPutsTheChildBackAndSaysSo() =
        runTest {
            with(Child()) {
                seedKidBlock()
                val vm = childViewModel(UnsavableBlocks(blocks))
                vm.events.test {
                    vm.setBlockEnabled("kid", false)
                    assertEquals(BlockEvent.SwitchFailed, awaitItem())
                }
                assertEquals(listOf(false, true), deviceRepo.pushed.map { it.second.enabled })
            }
        }

    @Test
    fun aSwitchThatCannotBeSavedHereSaysSo() =
        runTest {
            blocks.upsert(cycleBlock())
            val vm = viewModel(UnsavableBlocks(blocks))
            vm.events.test {
                vm.setBlockEnabled("b1", false)
                assertEquals(BlockEvent.SwitchFailed, awaitItem())
            }
        }

    @Test
    fun aLockThatCannotBeSavedHereSaysSo() =
        runTest {
            val vm = viewModel(lockRepository = UnsavableLocks(locked))
            vm.events.test {
                vm.toggleAppLock(pkg("instagram"))
                assertEquals(BlockEvent.LockFailed, awaitItem())
            }
        }

    @Test
    fun theWarningShowsForAnEnabledBlockNothingCanEnforceAndGoesOnceGranted() =
        runTest {
            permissions.revokeAll()
            val vm = viewModel()
            assertFalse(vm.state.value.blockingOff)

            blocks.upsert(cycleBlock())
            assertTrue(vm.state.value.blockingOff)

            permissions.grantAll()
            assertFalse(vm.state.value.blockingOff)

            permissions.revokeAll()
            assertTrue(vm.state.value.blockingOff)
        }

    @Test
    fun theWarningIsOnlyShownWhileThisPhoneIsSelected() =
        runTest {
            permissions.revokeAll()
            devices.devices.value = listOf(device())
            blocks.upsert(cycleBlock())
            val vm = viewModel()

            vm.selectTarget(BlockTarget.Device("d1"))
            assertFalse(vm.state.value.blockingOff)

            vm.selectTarget(BlockTarget.ThisPhone)
            assertTrue(vm.state.value.blockingOff)
        }

    @Test
    fun switchingABlockOnSaysWhenNothingCanEnforceIt() =
        runTest {
            blocks.upsert(scheduleBlock(enabled = false))
            val vm = viewModel()
            val told = mutableListOf<Boolean>()

            permissions.revokeAll()
            vm.setBlockEnabled("b3", true) { told += it }
            vm.setBlockEnabled("b3", false) { told += it }
            permissions.grantAll()
            vm.setBlockEnabled("b3", true) { told += it }

            assertEquals(listOf(true, false, false), told)
        }

    @Test
    fun switchingAChildPhonesBlockOnDoesNotDependOnThisPhone() =
        runTest {
            permissions.revokeAll()
            devices.devices.value = listOf(device())
            blocks.upsert(limitBlock(id = "k1", target = BlockTarget.Device("d1"), enabled = false))
            val vm = viewModel()
            vm.selectTarget(BlockTarget.Device("d1"))
            val told = mutableListOf<Boolean>()

            vm.setBlockEnabled("k1", true) { told += it }

            assertEquals(listOf(false), told)
        }
}
