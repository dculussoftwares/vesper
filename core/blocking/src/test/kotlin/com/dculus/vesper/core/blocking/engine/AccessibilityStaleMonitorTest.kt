package com.dculus.vesper.core.blocking.engine

import com.dculus.vesper.core.blocking.permissions.PermissionsRepository
import com.dculus.vesper.core.model.Permissions
import com.dculus.vesper.core.usage.ResumeEvent
import com.dculus.vesper.core.usage.ResumeEventReader
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class AccessibilityStaleMonitorTest {
    private var now = 1_000_000L
    private val clock =
        object : Clock() {
            override fun getZone(): ZoneId = ZoneOffset.UTC

            override fun withZone(zone: ZoneId?): Clock = this

            override fun instant(): Instant = Instant.ofEpochMilli(now)
        }
    private val permissions = Permissions(usage = true, accessibility = true, overlay = true, notifications = true)
    private val health = EngineHealthMonitor(clock)
    private val arbiter =
        EngineModeArbiter(
            object : PermissionsRepository {
                override fun observe(): Flow<Permissions> = emptyFlow()

                override fun current() = permissions

                override fun needsRestrictedSettingsGuidance() = false
            },
            health,
            { true },
        )
    private val events = mutableListOf<ResumeEvent>()
    private var denied = false
    private val reader =
        object : ResumeEventReader {
            override fun resumedSince(
                fromMillis: Long,
                toMillis: Long,
            ): List<ResumeEvent> {
                if (denied) throw SecurityException("revoked")
                return events.filter { it.timeMillis in fromMillis until toMillis }
            }
        }
    private val screenOn = MutableStateFlow(true)
    private val rules = MutableStateFlow(true)
    private val monitor =
        AccessibilityStaleMonitor(
            reader,
            health,
            arbiter,
            object : com.dculus.vesper.core.blocking.standard.ActiveRules {
                override val hasActiveRules: StateFlow<Boolean> = rules
            },
            { screenOn },
            clock,
        )

    private fun bind() {
        health.onServiceConnected()
        arbiter.refresh()
        monitor.onScreen(true, now - 60_000)
    }

    @Test fun anAppChangeAccessibilityNeverSawMakesItStale() {
        bind()
        now += 30_000
        events += ResumeEvent("com.app", "A", now - 1_000)
        monitor.checkOnce()
        assertEquals(EngineMode.STANDARD, arbiter.mode.value)
    }

    @Test fun anAppChangeAccessibilitySawKeepsItInCharge() {
        bind()
        now += 30_000
        health.onAccessibilityEvent()
        events += ResumeEvent("com.app", "A", now - 1_000)
        monitor.checkOnce()
        assertEquals(EngineMode.ACCESSIBILITY, arbiter.mode.value)
    }

    @Test fun anEventWithinTheThresholdIsNotYetStale() {
        bind()
        now += 10_000
        events += ResumeEvent("com.app", "A", now - 1_000)
        monitor.checkOnce()
        assertEquals(EngineMode.ACCESSIBILITY, arbiter.mode.value)
    }

    @Test fun skipsWithoutRules() {
        bind()
        now += 30_000
        events += ResumeEvent("com.app", "A", now - 1_000)
        rules.value = false
        monitor.checkOnce()
        assertEquals(EngineMode.ACCESSIBILITY, arbiter.mode.value)
    }

    @Test fun skipsWhileTheScreenIsOff() {
        bind()
        now += 30_000
        events += ResumeEvent("com.app", "A", now - 1_000)
        monitor.onScreen(false)
        monitor.checkOnce()
        assertEquals(EngineMode.ACCESSIBILITY, arbiter.mode.value)
    }

    @Test fun countsOnlyFromTheScreenComingOn() {
        bind()
        now += 60_000
        monitor.onScreen(true) // woke just now: accessibility had nothing to report before
        now += 5_000
        events += ResumeEvent("com.app", "A", now - 1_000)
        monitor.checkOnce()
        assertEquals(EngineMode.ACCESSIBILITY, arbiter.mode.value)
    }

    @Test fun withoutUsageAccessTheCheckIsSkipped() {
        bind()
        now += 30_000
        denied = true
        monitor.checkOnce()
        assertEquals(EngineMode.ACCESSIBILITY, arbiter.mode.value)
    }

    @Test fun anAccessibilityEventAfterwardsGivesTheSourceBack() {
        bind()
        now += 30_000
        events += ResumeEvent("com.app", "A", now - 1_000)
        monitor.checkOnce()
        assertEquals(EngineMode.STANDARD, arbiter.mode.value)
        assertEquals(true, health.onAccessibilityEvent())
        arbiter.refresh()
        assertEquals(EngineMode.ACCESSIBILITY, arbiter.mode.value)
    }

    @Test fun theLoopReadsTheModeAndChecksEveryTenSeconds() =
        runTest {
            health.onServiceConnected()
            val job = launch { monitor.run() }
            runCurrent()
            assertEquals(EngineMode.OFF, arbiter.mode.value)
            advanceTimeBy(AccessibilityStaleMonitor.CHECK_MS + 1)
            assertEquals(EngineMode.ACCESSIBILITY, arbiter.mode.value)
            job.cancel()
        }
}
