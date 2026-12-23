package com.dculus.vesper.feature.devices

import androidx.lifecycle.SavedStateHandle
import com.dculus.vesper.core.model.Bedtime
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.FamilyLimits
import com.dculus.vesper.core.model.LinkedDevice
import com.dculus.vesper.core.model.TimeRange
import com.dculus.vesper.core.sync.BonusEvent
import com.dculus.vesper.core.sync.CommandSender
import com.dculus.vesper.core.sync.CommandStatus
import com.dculus.vesper.core.sync.Delivery
import com.dculus.vesper.core.sync.DeviceApp
import com.dculus.vesper.core.sync.FakeAuthRepository
import com.dculus.vesper.core.sync.FakeCommandRepository
import com.dculus.vesper.core.sync.FakeFamilyLimitsRepository
import com.dculus.vesper.core.sync.FakeRemoteDeviceRepository
import com.dculus.vesper.core.testing.FakeLinkedDevicesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class FamilyLimitsViewModelTest {
    private val now = Instant.parse("2026-10-17T10:30:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val kid: LinkedDevice = device(id = "kid").copy(familyVersion = 1, todayMins = 90, online = true)
    private val devices = FakeLinkedDevicesRepository(listOf(kid))
    private val limits = FakeFamilyLimitsRepository()
    private val remote = FakeRemoteDeviceRepository()
    private val commands = FakeCommandRepository()
    private val auth = FakeAuthRepository()
    private val dispatcher = UnconfinedTestDispatcher()
    private val bedtime = Bedtime(TimeRange.parse("21:00–07:00"), DaysOfWeek.ALL)
    private val events = mutableListOf<FamilyEvent>()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun TestScope.viewModel(): FamilyLimitsViewModel {
        auth.signInWithEmail("p@example.com", "pw")
        val vm =
            FamilyLimitsViewModel(
                SavedStateHandle(mapOf("deviceId" to "kid")),
                devices,
                limits,
                remote,
                CommandSender(commands),
                auth,
                clock,
            )
        backgroundScope.launch(dispatcher) { vm.state.collect {} }
        backgroundScope.launch(dispatcher) { vm.messages.collect { events += it } }
        runCurrent()
        return vm
    }

    @Test
    fun showsTheLimitsWithTodaysBonusAndTimeLeft() =
        runTest(dispatcher) {
            limits.limits.value = FamilyLimits(dailyMins = 120)
            limits.bonuses.value =
                listOf(
                    BonusEvent(30, null, now, CommandStatus.DONE),
                    BonusEvent(15, null, null, CommandStatus.PENDING),
                    BonusEvent(60, null, now, CommandStatus.FAILED),
                    BonusEvent(60, "a.b", now, CommandStatus.DONE),
                    BonusEvent(60, null, now.minusSeconds(86_400), CommandStatus.DONE),
                )
            val state = viewModel().state.first { it != null }!!
            assertTrue(state.supported)
            assertEquals(45, state.bonusTodayMins)
            assertEquals(75, state.leftMins)
            assertFalse(state.usedUp)
        }

    @Test
    fun saysWhenTheLimitIsUsedUp() =
        runTest(dispatcher) {
            limits.limits.value = FamilyLimits(dailyMins = 60)
            assertTrue(viewModel().state.value!!.usedUp)
        }

    @Test
    fun anOlderKidsAppIsNotSupported() =
        runTest(dispatcher) {
            devices.devices.value = listOf(kid.copy(familyVersion = null))
            assertFalse(viewModel().state.value!!.supported)
        }

    @Test
    fun limitsNotReadYetStayUnknown() =
        runTest(dispatcher) {
            limits.limits.value = null
            // The other listeners have nothing to wait for; this one stands for an empty offline cache.
            assertNull(viewModel().state.value?.limits)
        }

    @Test
    fun savesEachSettingAndSaysSo() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.setDailyLimit(90)
            vm.setBedtime(bedtime)
            vm.setDailyLimit(null)
            runCurrent()
            assertEquals(listOf(90, null), limits.dailyWrites)
            assertEquals(listOf<Bedtime?>(bedtime), limits.bedtimeWrites)
            val name = kid.name
            assertEquals(
                listOf<FamilyEvent>(
                    FamilyEvent.DailySaved(name, true),
                    FamilyEvent.BedtimeSaved(name, true),
                    FamilyEvent.DailySaved(name, false),
                ),
                events,
            )
        }

    @Test
    fun aWriteWithNoAnswerAppliesLater() =
        runTest(dispatcher) {
            limits.offline = true
            viewModel().setDailyLimit(90)
            advanceTimeBy(Delivery.OFFLINE_AFTER_MILLIS + 1)
            assertEquals(listOf<FamilyEvent>(FamilyEvent.Offline(kid.name)), events)
        }

    @Test
    fun aRefusedWriteFails() =
        runTest(dispatcher) {
            limits.failing = true
            viewModel().setBedtime(bedtime)
            runCurrent()
            assertEquals(listOf<FamilyEvent>(FamilyEvent.Failed(kid.name)), events)
        }

    @Test
    fun givingTimeSendsTheCommandWithOrWithoutAnApp() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.giveTime(30, null)
            vm.giveTime(15, DeviceApp("a.yt", "YouTube"))
            runCurrent()
            assertEquals(
                listOf<Map<String, Any?>>(mapOf("mins" to 30), mapOf("mins" to 15, "pkg" to "a.yt")),
                commands.sent.map { it.payload },
            )
            assertTrue(commands.sent.all { it.type == "BONUS_TIME" })
            assertEquals(FamilyEvent.Gave(kid.name, 15, "YouTube"), events.last())
        }
}
