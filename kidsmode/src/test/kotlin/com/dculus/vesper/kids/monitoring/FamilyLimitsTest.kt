package com.dculus.vesper.kids.monitoring

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.dculus.vesper.core.blocking.engine.TemporaryAllowances
import com.dculus.vesper.core.model.Bedtime
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.FamilyLimits
import com.dculus.vesper.core.model.TemporaryAllowance
import com.dculus.vesper.core.model.TimeRange
import com.dculus.vesper.core.sync.CommandContext
import com.dculus.vesper.core.sync.DeviceAuth
import com.dculus.vesper.core.sync.DeviceTarget
import com.dculus.vesper.core.sync.FakeDeviceBlocksRepository
import com.dculus.vesper.core.sync.FakeFamilyLimitsRepository
import com.dculus.vesper.core.sync.RemoteCommand
import com.dculus.vesper.core.testing.FakeBlockRepository
import com.dculus.vesper.core.testing.FakeLockedAppsRepository
import com.dculus.vesper.core.testing.FakeSettingsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

private class MovableClock(
    var now: Instant,
    var currentZone: ZoneId = ZoneOffset.UTC,
) : Clock() {
    override fun getZone(): ZoneId = currentZone

    override fun withZone(zone: ZoneId): Clock = this

    override fun instant(): Instant = now
}

private class MemoryAllowances : TemporaryAllowances {
    val grants = mutableMapOf<String, Instant>()

    override fun observe() = flowOf(grants.map { TemporaryAllowance(it.key, it.value) })

    override fun grant(
        pkg: String,
        until: Instant,
    ) {
        grants.merge(pkg, until) { a, b -> maxOf(a, b) }
    }

    override fun clear() = grants.clear()
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FamilyLimitsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val target = DeviceTarget("parent-1", "device-1")
    private val clock = MovableClock(Instant.parse("2026-01-05T18:00:00Z"))
    private val limits = FamilyLimits(120, Bedtime(TimeRange.parse("21:00–07:00"), DaysOfWeek.WEEKDAYS))
    private val allowances = MemoryAllowances()
    private val links =
        object : ParentLinkStore {
            override var parentName: String? = "Asha"
            override var parentUid: String? = "parent-1"
            override var deviceId: String? = "device-1"
        }
    private val signedIn =
        object : DeviceAuth {
            override val uid = flowOf<String?>("child")

            override suspend fun ensureSignedIn() = "child"
        }
    private val mirror =
        ParentRulesMirror(
            FakeDeviceBlocksRepository(),
            signedIn,
            FakeBlockRepository(),
            FakeLockedAppsRepository(),
            FakeSettingsRepository(),
            links,
        )

    private val file by lazy { folder.newFile("family.preferences_pb").also { it.delete() } }

    /** A store over [file], as after a restart of the process once [job] of the previous one is cancelled. */
    private fun TestScope.store(job: Job = Job()) =
        FamilyRulesStore(
            PreferenceDataStoreFactory.create(
                scope = kotlinx.coroutines.CoroutineScope(coroutineContext + job),
            ) { file },
            clock,
        ) to job

    private fun bonus(
        id: String,
        created: Instant? = clock.now,
    ) = CommandContext(id, created?.toEpochMilli())

    private val today = LocalDate.parse("2026-01-05")

    @Test
    fun theCopyOnThePhoneSurvivesARestartWithNoNetwork() =
        runTest(UnconfinedTestDispatcher()) {
            val (first, job) = store()
            first.setLimits(limits)
            first.addDayBonus("c1", today, 30)
            job.cancel()
            job.join()

            val (second, secondJob) = store()
            val rules = second.observe().first()
            assertEquals(limits, rules.limits)
            assertEquals(30, rules.bonusMins(today))
            secondJob.cancel()
        }

    @Test
    fun aRedeliveredBonusCountsOnceAndDifferentOnesAddUp() =
        runTest(UnconfinedTestDispatcher()) {
            val (store, job) = store()
            val handler = BonusTimeHandler(store, allowances, mirror, clock)
            handler.handle(RemoteCommand.BonusTime(15), bonus("c1"))
            handler.handle(RemoteCommand.BonusTime(15), bonus("c1"))
            handler.handle(RemoteCommand.BonusTime(30), bonus("c2"))
            assertEquals(45, store.observe().first().bonusMins(today))
            job.cancel()
        }

    @Test
    fun aBonusBelongsToTheDayItWasGivenInThePhonesZone() =
        runTest(UnconfinedTestDispatcher()) {
            val (store, job) = store()
            val handler = BonusTimeHandler(store, allowances, mirror, clock)
            // Delivered the next morning: it was yesterday's.
            val given = clock.now
            clock.now = given.plus(Duration.ofHours(14))
            handler.handle(RemoteCommand.BonusTime(15), bonus("c1", given))
            assertEquals(0, store.observe().first().bonusMins(today.plusDays(1)))
            assertEquals(15, store.observe().first().bonusMins(today))

            // 20:00 UTC is already the 6th in Kolkata.
            clock.currentZone = ZoneId.of("Asia/Kolkata")
            handler.handle(RemoteCommand.BonusTime(30), bonus("c2", Instant.parse("2026-01-05T20:00:00Z")))
            assertEquals(30, store.observe().first().bonusMins(today.plusDays(1)))
            job.cancel()
        }

    @Test
    fun anAppBonusOpensTheAppOnceHoweverOftenItArrives() =
        runTest(UnconfinedTestDispatcher()) {
            val (store, job) = store()
            val handler = BonusTimeHandler(store, allowances, mirror, clock)
            val start = clock.now
            handler.handle(RemoteCommand.BonusTime(30, "a.b"), bonus("c1"))
            clock.now = start.plus(Duration.ofMinutes(10))
            handler.handle(RemoteCommand.BonusTime(30, "a.b"), bonus("c1"))
            assertEquals(start.plus(Duration.ofMinutes(30)), allowances.grants["a.b"])
            assertTrue(
                store
                    .observe()
                    .first()
                    .bonuses
                    .isEmpty(),
            )
            job.cancel()
        }

    @Test
    fun nothingIsGivenAfterTheUnlink() =
        runTest(UnconfinedTestDispatcher()) {
            val (store, job) = store()
            links.parentUid = null
            assertFailsWith<IllegalStateException> {
                BonusTimeHandler(store, allowances, mirror, clock).handle(RemoteCommand.BonusTime(15), bonus("c1"))
            }
            job.cancel()
        }

    @Test
    fun mirrorsTheParentsLimitsAndKeepsThemUntilTheyAreKnown() =
        runTest(UnconfinedTestDispatcher()) {
            val (store, job) = store()
            store.setLimits(limits)
            val remote = FakeFamilyLimitsRepository().apply { this.limits.value = null }
            val running = launch { FamilyLimitsMirror(remote, signedIn, store, mirror).run(target) }
            assertEquals(1, remote.supportReports)
            // Offline with nothing cached: the phone keeps what it had.
            assertEquals(limits, store.observe().first().limits)

            remote.limits.value = FamilyLimits(dailyMins = 60)
            assertEquals(FamilyLimits(dailyMins = 60), store.observe().first { it.limits.bedtime == null }.limits)
            running.cancel()
            job.cancel()
        }

    @Test
    fun clearingForgetsEverything() =
        runTest(UnconfinedTestDispatcher()) {
            val (store, job) = store()
            store.setLimits(limits)
            store.addDayBonus("c1", today, 30)
            store.clear()
            val rules = store.observe().first()
            assertTrue(rules.limits.isEmpty && rules.bonuses.isEmpty())
            job.cancel()
        }
}
