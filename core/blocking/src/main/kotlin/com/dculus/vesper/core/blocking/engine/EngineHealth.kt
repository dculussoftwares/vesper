package com.dculus.vesper.core.blocking.engine

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.Clock
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What the permission-health screens (M5-03, M6-05) can say about the blocking engine.
 *
 * [serviceBound] is true between the accessibility service connecting and unbinding; a reboot, a process death or a
 * force-stop leaves it false until the system rebinds the service (a force-stop keeps it off until the user turns
 * the service on again). [lastEventAt] is when the service last saw a window change in this process, or `null`.
 */
data class EngineHealth(
    val serviceBound: Boolean = false,
    val lastEventAt: Instant? = null,
    /** Which source feeds the engine right now; [EngineMode.OFF] when none can. */
    val mode: EngineMode = EngineMode.OFF,
    /** When the accessibility service last showed life (connecting, or a window event); `null` while unbound. */
    val accessibilitySeenAt: Instant? = null,
    /** The bound accessibility service stopped reporting while apps kept changing (see `isAccessibilityStale`). */
    val accessibilityStale: Boolean = false,
) {
    /** True when some source (Accessibility or the standard engine) is detecting the foreground app. */
    val running: Boolean get() = mode != EngineMode.OFF
}

/** Written by `ForegroundAppService`; read through [health]. */
@Singleton
class EngineHealthMonitor
    @Inject
    constructor(
        private val clock: Clock,
    ) {
        private val _health = MutableStateFlow(EngineHealth())
        val health: StateFlow<EngineHealth> = _health.asStateFlow()

        fun onServiceConnected() =
            _health.update {
                it.copy(serviceBound = true, accessibilitySeenAt = clock.instant(), accessibilityStale = false)
            }

        fun onServiceUnbound() =
            _health.update { it.copy(serviceBound = false, accessibilitySeenAt = null, accessibilityStale = false) }

        fun onModeChanged(mode: EngineMode) = _health.update { it.copy(mode = mode) }

        fun onEvent() = _health.update { it.copy(lastEventAt = clock.instant()) }

        /**
         * A window event reached the accessibility service: it is alive. Returns true when that ended a stale state,
         * so the caller re-reads the mode.
         */
        fun onAccessibilityEvent(): Boolean {
            var cleared = false
            _health.update {
                cleared = it.accessibilityStale
                val now = clock.instant()
                it.copy(lastEventAt = now, accessibilitySeenAt = now, accessibilityStale = false)
            }
            return cleared
        }

        /** Usage events show apps changing but the bound accessibility service reported nothing. */
        fun markAccessibilityStale() =
            _health.update { if (it.serviceBound) it.copy(accessibilityStale = true) else it }
    }
