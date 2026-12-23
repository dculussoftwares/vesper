package com.dculus.vesper.core.blocking.engine

import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val APP = "com.social"
private const val OTHER = "com.chat"
private const val MINUTE = 60_000L

class PausePassesTest {
    private var now = 0L
    private val passes = PausePasses { now }

    private fun openAnyway() {
        passes.grant(APP)
        passes.onForeground(APP)
    }

    private fun front(
        pkg: String?,
        forMs: Long,
    ) {
        passes.onForeground(pkg)
        now += forMs
    }

    @Test fun nothingIsCoveredWithoutAPass() {
        assertFalse(passes.covers(APP))
    }

    @Test fun aQuickSwitchOrShortScreenOffDoesNotAskAgain() {
        openAnyway()
        front(OTHER, MINUTE)
        front(APP, 1_000)
        front(null, 30_000)
        passes.onForeground(APP)
        assertTrue(passes.covers(APP))
        assertFalse(passes.covers(OTHER))
    }

    @Test fun leavingForMoreThanAMinuteEndsTheVisit() {
        openAnyway()
        front(OTHER, MINUTE / 2)
        // Still away: a later evaluation must not restart the minute.
        front("com.launcher", MINUTE / 2 + 1)
        passes.onForeground(APP)
        assertFalse(passes.covers(APP))
    }

    @Test fun itNeverEndsWhileTheAppIsInFront() {
        openAnyway()
        now += 60 * MINUTE
        passes.onForeground(APP)
        assertTrue(passes.covers(APP))
    }

    @Test fun afterFifteenMinutesTheNextOpeningAsksAgain() {
        openAnyway()
        front(APP, 15 * MINUTE)
        front(OTHER, 1_000)
        passes.onForeground(APP)
        assertFalse(passes.covers(APP))
    }

    @Test fun aShareSheetOrPermissionDialogIsNotLeaving() {
        openAnyway()
        front(APP, 20 * MINUTE)
        front("com.android.intentresolver", 1_000)
        front("com.google.android.permissioncontroller", 1_000)
        passes.onForeground(APP)
        assertTrue(passes.covers(APP))
    }

    @Test fun anAppThatNeverComesToTheFrontLosesThePass() {
        passes.grant(APP)
        now += MINUTE + 1
        assertFalse(passes.covers(APP))
    }

    @Test fun clearDropsEveryPass() {
        openAnyway()
        passes.clear()
        assertFalse(passes.covers(APP))
    }
}
