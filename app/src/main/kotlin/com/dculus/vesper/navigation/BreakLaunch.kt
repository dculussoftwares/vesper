package com.dculus.vesper.navigation

import android.content.Context
import android.content.Intent
import com.dculus.vesper.MainActivity
import com.dculus.vesper.core.analytics.AnalyticsEvents

private const val ACTION_TAKE_BREAK = "com.dculus.vesper.action.TAKE_BREAK"
private const val EXTRA_LAUNCH_SOURCE = "launch_source"

/** Where a "Take a break" tap came from, with the event it counts as. */
internal enum class LaunchSource(
    val event: String,
) {
    WIDGET(AnalyticsEvents.WIDGET_BREAK_TAPPED),
    TILE(AnalyticsEvents.TILE_BREAK_TAPPED),
}

/** Brings the app forward where it was. */
internal fun openAppIntent(context: Context): Intent =
    Intent(context, MainActivity::class.java)
        .setAction(Intent.ACTION_MAIN)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

/** Opens the app at the "Take a break" sheet. It asks only: the break starts when the person says so there. */
internal fun takeBreakIntent(
    context: Context,
    source: LaunchSource,
): Intent =
    Intent(context, MainActivity::class.java)
        .setAction(ACTION_TAKE_BREAK)
        .putExtra(EXTRA_LAUNCH_SOURCE, source.name)
        .addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
        )

/**
 * The widget or tile tap this intent carries, or null. A launch from the recent apps list repeats the old intent
 * and is not a new tap.
 */
internal fun Intent?.takeBreakSource(): LaunchSource? {
    val tapped =
        this != null && action == ACTION_TAKE_BREAK && flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0
    val name = if (tapped) this?.getStringExtra(EXTRA_LAUNCH_SOURCE) else null
    return LaunchSource.entries.firstOrNull { it.name == name }
}
