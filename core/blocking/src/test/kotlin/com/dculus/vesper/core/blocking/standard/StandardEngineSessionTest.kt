package com.dculus.vesper.core.blocking.standard

import com.dculus.vesper.core.blocking.ForegroundAppTracker
import com.dculus.vesper.core.blocking.ForegroundEnvironment
import com.dculus.vesper.core.blocking.engine.EngineHealthMonitor
import com.dculus.vesper.core.blocking.engine.EngineLifecycle
import com.dculus.vesper.core.blocking.engine.EngineModeArbiter
import com.dculus.vesper.core.blocking.engine.EngineRunner
import com.dculus.vesper.core.blocking.engine.ReceiverControl
import com.dculus.vesper.core.blocking.permissions.PermissionsRepository
import com.dculus.vesper.core.model.Permissions
import com.dculus.vesper.core.usage.ResumeEvent
import com.dculus.vesper.core.usage.ResumeEventReader
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Test
import java.time.Clock
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StandardEngineSessionTest {
    private var permissions = Permissions(usage = true, accessibility = false, overlay = true, notifications = true)
    private val health = EngineHealthMonitor(Clock.systemUTC())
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
    private val lifecycle =
        EngineLifecycle(
            object : EngineRunner {
                override fun start() = Unit

                override fun stop() = Unit
            },
            object : ReceiverControl {
                override fun register() = Unit

                override fun unregister() = Unit
            },
        )
    private val tracker =
        ForegroundAppTracker(
            object : ForegroundEnvironment {
                override val ownPackage = "own"

                override fun imePackages() = emptySet<String>()

                override fun isActivity(
                    packageName: String,
                    className: String,
                ): Boolean? = null

                override fun nowMillis() = 0L
            },
        )
    private val source =
        UsageEventsForegroundSource(
            object : ResumeEventReader {
                override fun resumedSince(
                    fromMillis: Long,
                    toMillis: Long,
                ): List<ResumeEvent> = emptyList()
            },
            tracker,
            health,
            object : ActiveRules {
                override val hasActiveRules = MutableStateFlow(false)
            },
            InteractiveScreen { MutableStateFlow(false) },
            Clock.systemUTC(),
            StandardTestDispatcher(),
        )
    private val session = StandardEngineSession(lifecycle, arbiter, source, tracker)

    private fun running() = EngineLifecycle.Owner.STANDARD in lifecycle.owners.value

    @Test
    fun startsOnlyInStandardMode() {
        permissions = permissions.copy(overlay = false)
        arbiter.refresh()
        assertFalse(session.start(Any()))
        assertFalse(running())
        permissions = permissions.copy(overlay = true)
        arbiter.refresh()
        assertTrue(session.start(Any()))
        assertTrue(running())
    }

    @Test
    fun aLateStopFromAReplacedRunLeavesTheNewRunsSession() {
        arbiter.refresh()
        val old = Any()
        val new = Any()
        session.start(old)
        // The replacement starts while the cancelled run has not reached its clean-up yet.
        session.start(new)
        session.stop(old)
        assertTrue(running())
        session.stop(new)
        assertFalse(running())
    }

    @Test
    fun theOwnerStopsItsOwnSession() {
        arbiter.refresh()
        val owner = Any()
        session.start(owner)
        session.stop(owner)
        assertEquals(emptySet(), lifecycle.owners.value)
    }
}
