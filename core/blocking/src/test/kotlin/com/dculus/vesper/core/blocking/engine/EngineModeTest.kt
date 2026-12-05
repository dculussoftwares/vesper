package com.dculus.vesper.core.blocking.engine

import org.junit.Test
import kotlin.test.assertEquals

class EngineModeTest {
    @Test fun accessibilityAlwaysWins() {
        for (usage in listOf(true, false)) {
            for (overlay in listOf(true, false)) {
                assertEquals(EngineMode.ACCESSIBILITY, resolveEngineMode(true, usage, overlay))
            }
        }
    }

    @Test fun standardNeedsUsageAndOverlay() {
        assertEquals(EngineMode.STANDARD, resolveEngineMode(false, usage = true, overlay = true))
        assertEquals(EngineMode.OFF, resolveEngineMode(false, usage = true, overlay = false))
        assertEquals(EngineMode.OFF, resolveEngineMode(false, usage = false, overlay = true))
        assertEquals(EngineMode.OFF, resolveEngineMode(false, usage = false, overlay = false))
    }

    @Test fun healthRunningFollowsMode() {
        assertEquals(false, EngineHealth().running)
        assertEquals(true, EngineHealth(mode = EngineMode.STANDARD).running)
        assertEquals(true, EngineHealth(mode = EngineMode.ACCESSIBILITY).running)
    }

    @Test fun aStaleAccessibilityServiceHandsOverToTheStandardEngine() {
        assertEquals(
            EngineMode.STANDARD,
            resolveEngineMode(true, usage = true, overlay = true, accessibilityStale = true),
        )
    }

    @Test fun aStaleAccessibilityServiceIsKeptWhenNothingCanTakeOver() {
        assertEquals(
            EngineMode.ACCESSIBILITY,
            resolveEngineMode(true, usage = true, overlay = false, accessibilityStale = true),
        )
        assertEquals(
            EngineMode.ACCESSIBILITY,
            resolveEngineMode(true, usage = true, overlay = true, standardAvailable = false, accessibilityStale = true),
        )
    }

    @Test fun anUnboundServiceIsStaleOrNotTheSame() {
        assertEquals(
            EngineMode.STANDARD,
            resolveEngineMode(false, usage = true, overlay = true, accessibilityStale = true),
        )
        assertEquals(EngineMode.OFF, resolveEngineMode(false, usage = false, overlay = true, accessibilityStale = true))
    }

    @Test fun standbyNeedsUsageOverlayAndASupportingApp() {
        assertEquals(true, standbyPossible(usage = true, overlay = true))
        assertEquals(false, standbyPossible(usage = true, overlay = false))
        assertEquals(false, standbyPossible(usage = false, overlay = true))
        assertEquals(false, standbyPossible(usage = true, overlay = true, standardAvailable = false))
    }

    @Test fun silenceIsStaleOnlyPastTheThreshold() {
        assertEquals(false, isAccessibilityStale(1_000, 1_000 + ACCESSIBILITY_STALE_AFTER_MS))
        assertEquals(true, isAccessibilityStale(1_000, 1_001 + ACCESSIBILITY_STALE_AFTER_MS))
        assertEquals(false, isAccessibilityStale(5_000, 1_000)) // the usage event is older than accessibility's life
    }

    @Test fun nothingToCompareIsNotStale() {
        assertEquals(false, isAccessibilityStale(null, 99_999))
        assertEquals(false, isAccessibilityStale(1_000, null))
        assertEquals(false, isAccessibilityStale(null, null))
    }
}
