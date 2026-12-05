package com.dculus.vesper.navigation

import android.content.Intent
import com.dculus.vesper.core.blocking.watchdog.AndroidWatchdogNotifier

/** Whether [intent] is the watchdog notice's tap: it asks for the screen that lists the permissions. */
internal fun Intent?.asksForHealth(): Boolean =
    this?.getBooleanExtra(AndroidWatchdogNotifier.EXTRA_OPEN_HEALTH, false) == true

/**
 * Pure: whether to navigate to the permission health screen now. Only once the start graph is known and it is the
 * main graph: during onboarding the system check already is the start screen, and before the flag loads there is
 * no NavHost to navigate in.
 */
internal fun shouldOpenHealth(
    requested: Boolean,
    startGraph: StartGraph?,
): Boolean = requested && startGraph == StartGraph.MAIN

/**
 * Pure: whether a launch (cold start, or a recreation) carries the request. A recreated activity (rotation, process
 * restore) still holds the original intent, and must not navigate again.
 */
internal fun healthRequestOnCreate(
    intent: Intent?,
    isRestoring: Boolean,
): Boolean = !isRestoring && intent.asksForHealth()
