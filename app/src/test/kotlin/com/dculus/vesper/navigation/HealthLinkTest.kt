package com.dculus.vesper.navigation

import android.content.Intent
import com.dculus.vesper.core.blocking.watchdog.AndroidWatchdogNotifier
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HealthLinkTest {
    private val notice = Intent().putExtra(AndroidWatchdogNotifier.EXTRA_OPEN_HEALTH, true)

    @Test fun onlyTheNoticeIntentAsksForHealth() {
        assertTrue(notice.asksForHealth())
        assertFalse(Intent().asksForHealth())
        assertFalse(Intent().putExtra(AndroidWatchdogNotifier.EXTRA_OPEN_HEALTH, false).asksForHealth())
        assertFalse((null as Intent?).asksForHealth())
    }

    @Test fun navigatesOnlyAfterOnboardingWhenTheGraphIsKnown() {
        assertTrue(shouldOpenHealth(true, StartGraph.MAIN))
        assertFalse(shouldOpenHealth(true, StartGraph.ONBOARDING))
        assertFalse(shouldOpenHealth(true, null))
        assertFalse(shouldOpenHealth(false, StartGraph.MAIN))
    }

    @Test fun coldStartTakesTheRequestButARecreationDoesNot() {
        assertTrue(healthRequestOnCreate(notice, isRestoring = false))
        assertFalse(healthRequestOnCreate(notice, isRestoring = true))
        assertFalse(healthRequestOnCreate(Intent(), isRestoring = false))
    }
}
