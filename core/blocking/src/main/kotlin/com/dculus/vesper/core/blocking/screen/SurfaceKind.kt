package com.dculus.vesper.core.blocking.screen

import com.dculus.vesper.core.blocking.engine.EngineMode

/** Which window family the block screen, warning pill and app timer are drawn in. */
enum class SurfaceKind { ACCESSIBILITY, OVERLAY, NONE }

/**
 * Pure choice of the [SurfaceKind] from the engine mode and what is actually available.
 *
 * The accessibility surface is used only while the engine runs on Accessibility ([EngineMode.ACCESSIBILITY]) and the
 * service is attached. After the stale handover the service is still bound but frozen, and a window added through a
 * frozen service may never appear, so [EngineMode.STANDARD] uses the overlay. When the preferred surface is missing
 * (Accessibility mode but not attached yet, or standard mode without the overlay permission) the other one is used
 * if it exists, so something can still be shown.
 */
fun chooseSurface(
    mode: EngineMode,
    accessibilityAttached: Boolean,
    overlayAvailable: Boolean,
): SurfaceKind =
    when {
        mode == EngineMode.ACCESSIBILITY && accessibilityAttached -> SurfaceKind.ACCESSIBILITY
        overlayAvailable -> SurfaceKind.OVERLAY
        accessibilityAttached -> SurfaceKind.ACCESSIBILITY
        else -> SurfaceKind.NONE
    }
