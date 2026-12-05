package com.dculus.vesper.core.blocking.standard

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ForegroundPromotionTest {
    private val logged = mutableListOf<String>()

    @Test fun anAllowedStartIsReported() {
        var started = false
        assertTrue(guardedStartForeground(logged::add) { started = true })
        assertTrue(started)
        assertEquals(emptyList(), logged)
    }

    @Test fun aRefusedStartIsLoggedAndAnsweredWithFalse() {
        val refused = guardedStartForeground(logged::add) { throw IllegalStateException("not allowed from background") }
        assertEquals(false, refused)
        assertEquals(1, logged.size)
        assertTrue("IllegalStateException" in logged.single() && "not allowed from background" in logged.single())
    }

    @Test fun aMissingForegroundPermissionIsHandledToo() {
        assertEquals(false, guardedStartForeground(logged::add) { throw SecurityException("no type permission") })
        assertTrue("no type permission" in logged.single())
    }

    @Test fun otherFailuresAreNotHidden() {
        var thrown: Throwable? = null
        try {
            guardedStartForeground(logged::add) { throw UnsupportedOperationException("bug") }
        } catch (e: UnsupportedOperationException) {
            thrown = e
        }
        assertTrue(thrown != null)
    }
}
