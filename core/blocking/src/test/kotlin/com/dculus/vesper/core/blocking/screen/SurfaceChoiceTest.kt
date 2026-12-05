package com.dculus.vesper.core.blocking.screen

import com.dculus.vesper.core.blocking.engine.EngineMode
import org.junit.Test
import kotlin.test.assertEquals

class SurfaceChoiceTest {
    private fun pick(
        mode: EngineMode,
        attached: Boolean,
        overlay: Boolean,
    ) = chooseSurface(mode, attached, overlay)

    @Test fun accessibilityModeAttachedUsesAccessibilityEvenWithOverlay() {
        assertEquals(SurfaceKind.ACCESSIBILITY, pick(EngineMode.ACCESSIBILITY, true, true))
        assertEquals(SurfaceKind.ACCESSIBILITY, pick(EngineMode.ACCESSIBILITY, true, false))
    }

    @Test fun standardModeUsesOverlayEvenWhenAccessibilityIsAttachedButFrozen() {
        assertEquals(SurfaceKind.OVERLAY, pick(EngineMode.STANDARD, true, true))
        assertEquals(SurfaceKind.OVERLAY, pick(EngineMode.STANDARD, false, true))
    }

    @Test fun accessibilityModeNotAttachedYetFallsBackToOverlay() {
        assertEquals(SurfaceKind.OVERLAY, pick(EngineMode.ACCESSIBILITY, false, true))
        assertEquals(SurfaceKind.NONE, pick(EngineMode.ACCESSIBILITY, false, false))
    }

    @Test fun standardWithoutOverlayFallsBackToAttachedAccessibility() {
        assertEquals(SurfaceKind.ACCESSIBILITY, pick(EngineMode.STANDARD, true, false))
        assertEquals(SurfaceKind.NONE, pick(EngineMode.STANDARD, false, false))
    }

    @Test fun offModePrefersOverlayThenAccessibility() {
        assertEquals(SurfaceKind.OVERLAY, pick(EngineMode.OFF, true, true))
        assertEquals(SurfaceKind.ACCESSIBILITY, pick(EngineMode.OFF, true, false))
        assertEquals(SurfaceKind.NONE, pick(EngineMode.OFF, false, false))
    }
}
