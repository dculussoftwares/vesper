package com.dculus.vesper.core.blocking

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.dculus.vesper.core.blocking.engine.EngineHealthMonitor
import com.dculus.vesper.core.blocking.engine.EngineLifecycle
import com.dculus.vesper.core.blocking.engine.EngineModeArbiter
import com.dculus.vesper.core.blocking.screen.BlockScreenLauncher
import com.dculus.vesper.core.blocking.standard.StandardEngineStarter
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Reports which app is in front. Listens to `TYPE_WINDOW_STATE_CHANGED` only and reads no window content. */
@AndroidEntryPoint
class ForegroundAppService : AccessibilityService() {
    @Inject lateinit var tracker: ForegroundAppTracker

    @Inject lateinit var launcher: BlockScreenLauncher

    @Inject lateinit var lifecycle: EngineLifecycle

    @Inject lateinit var arbiter: EngineModeArbiter

    @Inject lateinit var starter: StandardEngineStarter

    @Inject lateinit var health: EngineHealthMonitor

    @Inject internal lateinit var seeder: ForegroundSeeder

    @Inject internal lateinit var verifier: ForegroundVerifier

    // Main thread, like the events themselves: the tracker is only ever written from here.
    private val verifyScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val seedScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var seedJob: Job? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        BlockingLog.init(applicationContext)
        launcher.attach(this)
        // A rebind (reboot, update, the user toggling the service) must not trust a foreground app from before it.
        tracker.onScreenOff()
        health.onServiceConnected()
        // Acquire first: the standard engine stops itself when the mode turns to ACCESSIBILITY.
        lifecycle.acquire(EngineLifecycle.Owner.ACCESSIBILITY)
        arbiter.refresh()
        // Keeps the process alive (and is the fallback) from here on; a start the system refuses is only logged.
        starter.sync()
        seedForeground()
        verifyScope.coroutineContext.cancelChildren()
        verifyScope.launch { verifier.reconcile() }
    }

    /**
     * An app that was already open when the service connected sends no window event until the next switch. Read the
     * newest resume event of the last minutes and hand it to the tracker, unless a real window event got there first.
     */
    private fun seedForeground() {
        seedJob?.cancel()
        seedJob =
            seedScope.launch {
                val event = seeder.latestResume() ?: return@launch
                if (tracker.foreground.value != null) return@launch
                BlockingLog.log("Seed", "${event.pkg}/${event.className}")
                tracker.onWindowStateChanged(event.pkg, event.className)
            }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (health.onAccessibilityEvent()) {
            BlockingLog.log("Mode", "accessibility is reporting again")
            arbiter.refresh()
        }
        BlockingLog.log("Event", "${event.packageName}/${event.className}")
        verifier.onWindow(verifyScope, event.packageName?.toString(), event.className?.toString())
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        shutDown()
        tracker.onScreenOff()
        launcher.detach()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        shutDown()
        seedScope.cancel()
        super.onDestroy()
    }

    private fun shutDown() {
        seedJob?.cancel()
        verifyScope.coroutineContext.cancelChildren()
        health.onServiceUnbound()
        lifecycle.release(EngineLifecycle.Owner.ACCESSIBILITY)
        arbiter.refresh()
        // Accessibility was turned off: the standard engine takes over if it can (best effort from the background).
        starter.sync()
    }
}
