package com.dculus.vesper.core.blocking.watchdog

import com.dculus.vesper.core.blocking.engine.EngineHealthMonitor
import com.dculus.vesper.core.blocking.engine.EngineMode
import com.dculus.vesper.core.blocking.engine.EngineModeArbiter
import com.dculus.vesper.core.blocking.permissions.PermissionsRepository
import com.dculus.vesper.core.model.Permissions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EngineWatchdogTest {
    // --- pure decisions ---

    @Test fun nothingToEnforceIsNeverAProblem() {
        assertNull(watchdogProblem(false, EngineMode.OFF, accessibilityStuck = true, backgroundRestricted = true))
    }

    @Test fun aWorkingModeIsHealthy() {
        assertNull(watchdogProblem(true, EngineMode.ACCESSIBILITY, false, false))
        assertNull(watchdogProblem(true, EngineMode.STANDARD, true, false))
    }

    @Test fun offWithRulesIsAProblemAndNamesTheReason() {
        assertEquals(WatchdogProblem.NOTHING_CAN_BLOCK, watchdogProblem(true, EngineMode.OFF, false, false))
        assertEquals(WatchdogProblem.ACCESSIBILITY_STUCK, watchdogProblem(true, EngineMode.OFF, true, false))
    }

    @Test fun aRestrictedBackgroundWinsWhateverTheMode() {
        assertEquals(WatchdogProblem.BACKGROUND_RESTRICTED, watchdogProblem(true, EngineMode.STANDARD, false, true))
        assertEquals(WatchdogProblem.BACKGROUND_RESTRICTED, watchdogProblem(true, EngineMode.OFF, true, true))
    }

    @Test fun theNoticeComesAtMostOncePerSixHours() {
        val hour = 60 * 60 * 1_000L
        assertEquals(true, shouldPostWatchdogNotice(null, 0))
        assertEquals(false, shouldPostWatchdogNotice(0, 6 * hour - 1))
        assertEquals(true, shouldPostWatchdogNotice(0, 6 * hour))
        assertEquals(true, shouldPostWatchdogNotice(10 * hour, 5 * hour)) // the clock was set back
    }

    // --- the run ---

    private var now = 100_000_000L
    private val clock =
        object : Clock() {
            override fun getZone(): ZoneId = ZoneOffset.UTC

            override fun withZone(zone: ZoneId?): Clock = this

            override fun instant(): Instant = Instant.ofEpochMilli(now)
        }
    private var permissions = Permissions(usage = false, accessibility = false, overlay = false, notifications = true)
    private val repository =
        object : PermissionsRepository {
            override fun observe(): Flow<Permissions> = emptyFlow()

            override fun current() = permissions

            override fun needsRestrictedSettingsGuidance() = false
        }
    private val arbiter = EngineModeArbiter(repository, EngineHealthMonitor(clock), { true })
    private var hasRules = true
    private val posted = mutableListOf<WatchdogProblem>()
    private var cleared = 0
    private val notifier =
        object : WatchdogNotifier {
            override fun post(problem: WatchdogProblem) {
                posted += problem
            }

            override fun clear() {
                cleared++
            }
        }
    private val store =
        object : WatchdogStore {
            override var lastPostedAtMillis: Long? = null
        }
    private var restarts = 0
    private var upkeeps = 0

    private fun host(notifies: Boolean) =
        object : WatchdogHost {
            override val notifiesPerson = notifies

            override fun restart() {
                restarts++
            }

            override suspend fun housekeeping() {
                upkeeps++
            }
        }

    private val watchdog = EngineWatchdog(arbiter, repository, { hasRules }, notifier, store, clock)

    @Test fun restartsAndPostsOneNoticeWhenNothingCanBlock() =
        runTest {
            assertEquals(WatchdogProblem.NOTHING_CAN_BLOCK, watchdog.run(host(true)))
            assertEquals(1, restarts)
            assertEquals(1, upkeeps)
            assertEquals(listOf(WatchdogProblem.NOTHING_CAN_BLOCK), posted)
        }

    @Test fun doesNotRepeatTheNoticeWithinSixHours() =
        runTest {
            watchdog.run(host(true))
            now += 15 * 60_000
            watchdog.run(host(true))
            assertEquals(1, posted.size)
            now += 6 * 60 * 60_000
            watchdog.run(host(true))
            assertEquals(2, posted.size)
        }

    @Test fun clearsTheNoticeWhenBlockingWorks() =
        runTest {
            watchdog.run(host(true))
            permissions = permissions.copy(usage = true, overlay = true)
            assertNull(watchdog.run(host(true)))
            assertEquals(1, cleared)
        }

    @Test fun kidsOnlyRestartsAndLeavesTheAlertToTheParentWatcher() =
        runTest {
            assertEquals(WatchdogProblem.NOTHING_CAN_BLOCK, watchdog.run(host(false)))
            assertEquals(1, restarts)
            assertEquals(emptyList(), posted)
            assertEquals(0, cleared)
        }

    @Test fun staysQuietWithoutRules() =
        runTest {
            hasRules = false
            assertNull(watchdog.run(host(true)))
            assertEquals(emptyList(), posted)
        }

    @Test fun aRestrictedBackgroundIsReportedEvenThoughAnEngineIsListed() =
        runTest {
            permissions = permissions.copy(usage = true, overlay = true, backgroundRestricted = true)
            assertEquals(WatchdogProblem.BACKGROUND_RESTRICTED, watchdog.run(host(true)))
        }
}
