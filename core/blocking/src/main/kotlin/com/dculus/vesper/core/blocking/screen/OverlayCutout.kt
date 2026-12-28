package com.dculus.vesper.core.blocking.screen

import android.os.Build
import android.view.WindowManager

/**
 * Lets an overlay window draw into the display cutout. Android 11 added ALWAYS, which replaces SHORT_EDGES (not meant
 * for floating windows, deprecated for edge-to-edge in Android 15). Android 9 and 10 only have SHORT_EDGES.
 */
internal fun WindowManager.LayoutParams.drawIntoCutout() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }
}
