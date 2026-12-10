package com.dculus.vesper.core.blocking

import android.content.Intent
import com.dculus.vesper.core.blocking.standard.ActiveRules
import com.dculus.vesper.core.usage.ResumeEvent
import com.dculus.vesper.core.usage.ResumeEventReader
import com.dculus.vesper.core.usage.UsageAccess
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertEquals

/** Window event sequences seen on HyperOS, where an app's time limit never ran out. */
@OptIn(ExperimentalCoroutinesApi::class)
class ForegroundVerifierTest {
    private var now = 1_000L
    private val resumes = mutableListOf<ResumeEvent>()
    private var granted = true

    // No vendor knowledge: every window class of every package is "can't tell", only *Activity is an activity.
    private val env =
        object : ForegroundEnvironment {
            override val ownPackage = KIDS

            override fun imePackages(): Set<String> = emptySet()

            override fun isActivity(
                packageName: String,
                className: String,
            ): Boolean? = if (className.endsWith("Activity")) true else null

            override fun nowMillis() = now
        }
    private val tracker = ForegroundAppTracker(env)
    private val clock =
        object : Clock() {
            override fun getZone() = ZoneOffset.UTC

            override fun withZone(zone: java.time.ZoneId?): Clock = this

            override fun instant(): Instant = Instant.ofEpochMilli(now)
        }
    private val reader =
        object : ResumeEventReader {
            override fun resumedSince(
                fromMillis: Long,
                toMillis: Long,
            ) = resumes.filter { it.timeMillis >= fromMillis }
        }
    private val access =
        object : UsageAccess {
            override fun isGranted() = granted

            override fun settingsIntent(): Intent = error("unused")
        }

    private fun TestScope.verifier() =
        ForegroundVerifier(
            tracker,
            env,
            reader,
            access,
            { flowOf(true) },
            object : ActiveRules {
                override val hasActiveRules = MutableStateFlow(true)
            },
            clock,
            StandardTestDispatcher(testScheduler),
        )

    private fun resumed(pkg: String) {
        now += 10
        resumes += ResumeEvent(pkg, "$pkg.MainActivity", now)
    }

    private fun TestScope.window(
        verifier: ForegroundVerifier,
        pkg: String,
        className: String = FRAME,
    ) {
        now += 10
        verifier.onWindow(this, pkg, className)
    }

    private fun front() = tracker.foreground.value?.packageName

    @Test
    fun windowsDrawnOverAnAppDoNotTakeItsPlace() =
        runTest {
            val verifier = verifier()
            resumed(INSTAGRAM)
            window(verifier, INSTAGRAM, "$INSTAGRAM.MainActivity")
            // Our timer tab, the volume panel, and a window of a vendor nobody has heard of yet.
            for (pkg in listOf(KIDS, "miui.systemui.plugin", "com.example.floating")) {
                window(verifier, pkg)
                advanceUntilIdle()
                assertEquals(INSTAGRAM, front())
            }
        }

    @Test
    fun anAppThatOnlyReportsAPlainViewIsStillTaken() =
        runTest {
            val verifier = verifier()
            resumed(INSTAGRAM)
            window(verifier, INSTAGRAM, "android.view.View")
            advanceUntilIdle()
            assertEquals(INSTAGRAM, front())
        }

    @Test
    fun aStartingWindowThatComesBeforeTheResumeIsTakenOnceTheAppResumes() =
        runTest {
            val verifier = verifier()
            resumed(LAUNCHER)
            window(verifier, LAUNCHER, "$LAUNCHER.LauncherActivity")
            window(verifier, INSTAGRAM)
            advanceTimeBy(300)
            assertEquals(LAUNCHER, front())
            resumed(INSTAGRAM)
            advanceUntilIdle()
            assertEquals(INSTAGRAM, front())
        }

    @Test
    fun anEmptyHistoryDoesNotLetAFloatingWindowPushTheAppOut() =
        runTest {
            val verifier = verifier()
            window(verifier, INSTAGRAM, "$INSTAGRAM.MainActivity")
            window(verifier, "com.example.floating")
            advanceUntilIdle()
            assertEquals(INSTAGRAM, front())
        }

    @Test
    fun anOlderConfirmationDoesNotDropANewerWindow() =
        runTest {
            val verifier = verifier()
            resumed(LAUNCHER)
            window(verifier, LAUNCHER, "$LAUNCHER.LauncherActivity")
            window(verifier, WHATSAPP)
            window(verifier, INSTAGRAM)
            advanceTimeBy(1)
            resumed(WHATSAPP)
            advanceTimeBy(200)
            resumed(INSTAGRAM)
            advanceUntilIdle()
            assertEquals(INSTAGRAM, front())
        }

    @Test
    fun aNewerEventForTheAppInFrontBeatsAPendingCheck() =
        runTest {
            val verifier = verifier()
            window(verifier, LAUNCHER, "$LAUNCHER.LauncherActivity")
            resumed(WHATSAPP)
            window(verifier, WHATSAPP)
            // Back on the launcher before Usage Stats has caught up.
            window(verifier, LAUNCHER, "$LAUNCHER.LauncherActivity")
            advanceUntilIdle()
            assertEquals(LAUNCHER, front())
        }

    @Test
    fun aStaleCheckDoesNotReplaceWhatReconcileFound() =
        runTest {
            val verifier = verifier()
            resumed(LAUNCHER)
            window(verifier, LAUNCHER, "$LAUNCHER.LauncherActivity")
            window(verifier, WHATSAPP)
            val job = launch { verifier.reconcile() }
            resumed(INSTAGRAM)
            advanceTimeBy(ForegroundVerifier.RECONCILE_MS + 1)
            assertEquals(INSTAGRAM, front())
            job.cancel()
            // The last check of the waiting window gets an answer from before the switch.
            resumes.clear()
            resumed(WHATSAPP)
            advanceUntilIdle()
            assertEquals(INSTAGRAM, front())
        }

    @Test
    fun aConfirmationFromBeforeTheScreenWentOffIsDropped() =
        runTest {
            val verifier = verifier()
            resumed(LAUNCHER)
            window(verifier, INSTAGRAM)
            tracker.onScreenOff()
            resumed(INSTAGRAM)
            advanceUntilIdle()
            assertEquals(null, front())
        }

    @Test
    fun withoutUsageAccessEventsAreTakenAsTheyCome() =
        runTest {
            granted = false
            window(verifier(), INSTAGRAM)
            advanceUntilIdle()
            assertEquals(INSTAGRAM, front())
        }

    @Test
    fun aSwitchWithoutAnyWindowEventIsPickedUp() =
        runTest {
            val verifier = verifier()
            resumed(LAUNCHER)
            window(verifier, LAUNCHER, "$LAUNCHER.LauncherActivity")
            val job = launch { verifier.reconcile() }
            resumed(INSTAGRAM)
            advanceTimeBy(ForegroundVerifier.RECONCILE_MS + 1)
            assertEquals(INSTAGRAM, front())
            job.cancel()
        }

    @Test
    fun anOlderResumeNeverOverridesWhatTheServiceReported() =
        runTest {
            val verifier = verifier()
            resumed(INSTAGRAM)
            window(verifier, LAUNCHER, "$LAUNCHER.LauncherActivity")
            val job = launch { verifier.reconcile() }
            advanceTimeBy(ForegroundVerifier.RECONCILE_MS * 3)
            assertEquals(LAUNCHER, front())
            job.cancel()
        }

    private companion object {
        const val KIDS = "com.dculus.vesper.kids"
        const val INSTAGRAM = "com.instagram.android"
        const val LAUNCHER = "com.miui.home"
        const val WHATSAPP = "com.whatsapp"
        const val FRAME = "android.widget.FrameLayout"
    }
}
