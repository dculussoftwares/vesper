package com.dculus.vesper.core.blocking.engine

import com.dculus.vesper.core.blocking.BlockingLog
import com.dculus.vesper.core.blocking.permissions.PermissionsRepository
import com.dculus.vesper.core.blocking.standard.StandardSupport
import com.dculus.vesper.core.model.Permissions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Which source tells the engine what is in front. */
enum class EngineMode {
    /** Nothing can detect the foreground app: a permission is missing and Accessibility is off. */
    OFF,

    /** The accessibility service reports window changes. Wins whenever it is bound. */
    ACCESSIBILITY,

    /** Usage access + Display over other apps: usage events are polled by a foreground service. */
    STANDARD,
}

/**
 * Pure choice of the [EngineMode]; one source at a time, so time is never booked twice. [standardAvailable] is false
 * in an app that does not declare the standard engine's service (the Kids app). [accessibilityStale] means the
 * accessibility service is bound but stopped reporting while usage events show apps changing: the standard engine
 * takes over if it can, and Accessibility stays the source when nothing else can detect the foreground app.
 */
fun resolveEngineMode(
    accessibilityBound: Boolean,
    usage: Boolean,
    overlay: Boolean,
    standardAvailable: Boolean = true,
    accessibilityStale: Boolean = false,
): EngineMode {
    val standard = standbyPossible(usage, overlay, standardAvailable)
    return when {
        accessibilityBound && !(accessibilityStale && standard) -> EngineMode.ACCESSIBILITY
        standard -> EngineMode.STANDARD
        else -> EngineMode.OFF
    }
}

/**
 * Whether the standard engine can run at all (Usage access + Display over other apps in an app that hosts it). The
 * phone app keeps its foreground service up while this holds, even with Accessibility working: the service keeps the
 * process alive and is the fallback, so it only stops when this turns false.
 */
fun standbyPossible(
    usage: Boolean,
    overlay: Boolean,
    standardAvailable: Boolean = true,
): Boolean = standardAvailable && usage && overlay

/**
 * Whether anything on this phone can block right now: the Accessibility service is running, or the standard engine
 * can run ([resolveEngineMode]). Notifications are not needed to block. For the phone app, which hosts both engines.
 */
fun canBlockNow(permissions: Permissions): Boolean =
    resolveEngineMode(permissions.accessibilityWorking, permissions.usage, permissions.overlay) != EngineMode.OFF

/** How far a usage event may be ahead of the accessibility service's last sign of life before it counts as frozen. */
const val ACCESSIBILITY_STALE_AFTER_MS = 15_000L

/**
 * Pure: the accessibility service is frozen when Usage Stats saw an app come to the front more than
 * [thresholdMillis] after the service last reported anything (an event, or connecting). Without either time there is
 * nothing to compare, so the service is not called stale.
 */
fun isAccessibilityStale(
    accessibilitySeenAtMillis: Long?,
    usageEventAtMillis: Long?,
    thresholdMillis: Long = ACCESSIBILITY_STALE_AFTER_MS,
): Boolean =
    accessibilitySeenAtMillis != null &&
        usageEventAtMillis != null &&
        usageEventAtMillis > accessibilitySeenAtMillis + thresholdMillis

/**
 * Holds the current [EngineMode]. Call [refresh] when something it depends on may have changed: the accessibility
 * service (un)binds, the app comes back to the front, a permission read fails.
 */
@Singleton
class EngineModeArbiter
    @Inject
    constructor(
        private val permissions: PermissionsRepository,
        private val health: EngineHealthMonitor,
        private val support: StandardSupport,
    ) {
        private val _mode = MutableStateFlow(EngineMode.OFF)
        val mode: StateFlow<EngineMode> = _mode.asStateFlow()

        private val _standbyPossible = MutableStateFlow(false)

        /** Whether the standard engine's service should be up ([standbyPossible]), whichever mode is active. */
        val standbyPossible: StateFlow<Boolean> = _standbyPossible.asStateFlow()

        fun refresh(): EngineMode {
            val p = permissions.current()
            val h = health.health.value
            val declared = support.declared()
            val next = resolveEngineMode(h.serviceBound, p.usage, p.overlay, declared, h.accessibilityStale)
            if (next != _mode.value) {
                BlockingLog.log(
                    "Mode",
                    "${_mode.value} -> $next (accessibility=${h.serviceBound} stale=${h.accessibilityStale} " +
                        "usage=${p.usage} overlay=${p.overlay})",
                )
            }
            _mode.value = next
            _standbyPossible.value = standbyPossible(p.usage, p.overlay, declared)
            health.onModeChanged(next)
            return next
        }
    }
