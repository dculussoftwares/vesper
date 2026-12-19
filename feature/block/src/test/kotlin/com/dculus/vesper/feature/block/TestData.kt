package com.dculus.vesper.feature.block

import com.dculus.vesper.core.model.AppInfo
import com.dculus.vesper.core.model.Block
import com.dculus.vesper.core.model.BlockDraft
import com.dculus.vesper.core.model.BlockSource
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.KnownApps
import com.dculus.vesper.core.model.LimitPeriod
import com.dculus.vesper.core.model.LinkedDevice
import com.dculus.vesper.core.model.TimeRange
import com.dculus.vesper.core.sync.CommandSender
import com.dculus.vesper.core.sync.FakeAuthRepository
import com.dculus.vesper.core.sync.FakeCommandRepository
import com.dculus.vesper.core.sync.FakeDeviceBlocksRepository
import com.dculus.vesper.core.sync.FakeRemoteDeviceRepository
import com.dculus.vesper.core.sync.ParentDeviceBlocks
import com.dculus.vesper.core.testing.FakeLinkedDevicesRepository
import com.dculus.vesper.core.testing.TestClock
import com.dculus.vesper.core.usage.DayUsageStats
import com.dculus.vesper.core.usage.UsageAverages
import com.dculus.vesper.core.usage.UsageRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import java.time.Instant
import java.time.LocalDate

/** A [ChildPhone] with nobody signed in: nothing to read or send. */
fun noChildPhone() =
    ChildPhone(
        FakeAuthRepository(),
        FakeRemoteDeviceRepository(),
        CommandSender(FakeCommandRepository()),
        FakeLinkedDevicesRepository(),
        TestClock(),
    )

/** A parent account that is signed in, with the blocks it sends to child phones kept in [repository]. */
fun noDeviceBlocks(repository: FakeDeviceBlocksRepository = FakeDeviceBlocksRepository()) =
    ParentDeviceBlocks(
        FakeAuthRepository().also {
            runBlocking { it.signInWithEmail("parent@example.com", "pw") }
        },
        repository,
    )

fun pkg(id: String): String = KnownApps.packages.getValue(id)

private val Epoch: Instant = Instant.parse("2026-01-01T00:00:00Z")

fun cycleBlock(
    id: String = "b1",
    target: BlockTarget = BlockTarget.ThisPhone,
    enabled: Boolean = true,
) = Block(
    id = id,
    target = target,
    type = BlockType.CYCLE,
    name = "Mindful scrolling",
    apps = setOf(pkg("instagram"), pkg("youtube")),
    limitMins = null,
    period = null,
    useMins = 10,
    restMins = 30,
    range = null,
    durationMins = null,
    startedAt = null,
    days = DaysOfWeek.ALL,
    enabled = enabled,
    createdAt = Epoch,
    source = BlockSource.TEMPLATE,
)

fun limitBlock(
    id: String = "b2",
    target: BlockTarget = BlockTarget.ThisPhone,
    enabled: Boolean = true,
) = Block(
    id = id,
    target = target,
    type = BlockType.LIMIT,
    name = "Social limit",
    apps = setOf(pkg("reddit"), pkg("x")),
    limitMins = 30,
    period = LimitPeriod.DAILY,
    useMins = null,
    restMins = null,
    range = null,
    durationMins = null,
    startedAt = null,
    days = DaysOfWeek.ALL,
    enabled = enabled,
    createdAt = Epoch.plusSeconds(1),
    source = BlockSource.MANUAL,
)

fun scheduleBlock(
    id: String = "b3",
    target: BlockTarget = BlockTarget.ThisPhone,
    enabled: Boolean = false,
) = Block(
    id = id,
    target = target,
    type = BlockType.SCHEDULE,
    name = "Work hours",
    apps = setOf(pkg("instagram"), pkg("youtube"), pkg("reddit")),
    limitMins = null,
    period = null,
    useMins = null,
    restMins = null,
    range = TimeRange.parse("09:00–17:00"),
    durationMins = null,
    startedAt = null,
    days = DaysOfWeek.WEEKDAYS,
    enabled = enabled,
    createdAt = Epoch.plusSeconds(2),
    source = BlockSource.MANUAL,
)

fun device(
    id: String = "d1",
    name: String = "Aarav's phone",
) = LinkedDevice(id, name, "Pixel 6a", 80, null, true, Epoch, emptyList(), emptyList(), null)

class FakeUsageRepository(
    initial: DayUsageStats = DayUsageStats.empty(LocalDate.of(2026, 1, 1)),
) : UsageRepository {
    val today = MutableStateFlow(initial)

    override fun today(): Flow<DayUsageStats> = today

    override fun requestRefresh() = Unit

    override fun day(date: LocalDate): Flow<DayUsageStats?> = emptyFlow()

    override fun averages(): Flow<UsageAverages> = emptyFlow()

    override fun blockedToday(): Flow<Int> = emptyFlow()

    override suspend fun backfill() = Unit
}
