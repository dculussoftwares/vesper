package com.dculus.vesper.core.model

import org.junit.Test
import kotlin.test.assertEquals

class PermissionsTest {
    private val all = Permissions(usage = true, accessibility = true, overlay = true, notifications = true)

    @Test fun accessibilityThatIsOnAndBoundWorks() {
        assertEquals(true, all.accessibilityWorking)
        assertEquals(false, all.accessibilityStuck)
    }

    @Test fun accessibilityOnButNotBoundIsStuckAndDoesNotCountAsAnEngine() {
        val stuck =
            Permissions(
                usage = false,
                accessibility = true,
                overlay = false,
                notifications = true,
                accessibilityRunning = false,
            )
        assertEquals(true, stuck.accessibilityStuck)
        assertEquals(false, stuck.accessibilityWorking)
        assertEquals(false, stuck.canBlockInEitherMode)
    }

    @Test fun aStuckServiceStillLetsTheStandardEngineBlock() {
        assertEquals(true, all.copy(accessibilityRunning = false).canBlockInEitherMode)
    }

    @Test fun switchedOffAccessibilityIsNotStuck() {
        assertEquals(false, all.copy(accessibility = false, accessibilityRunning = false).accessibilityStuck)
    }

    @Test fun theDefaultsRaiseNoAlarm() {
        assertEquals(true, all.accessibilityRunning)
        assertEquals(false, all.backgroundRestricted)
    }
}
