package com.dculus.vesper.core.sync

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class RemoteDeviceMappingTest {
    private fun event(
        id: String,
        lock: Boolean,
        at: Long?,
        pkg: String = "app.one",
        status: CommandStatus = CommandStatus.DONE,
    ) = LockEvent(id, lock, pkg, at, status)

    @Test
    fun theLastCommandForAnAppWins() {
        val events = listOf(event("c", false, 3), event("a", true, 1), event("b", true, 2))
        assertEquals(emptySet(), lockedPackages(events))
        assertEquals(setOf("app.one"), lockedPackages(events.filter { it.id != "c" }))
    }

    @Test
    fun appsAreIndependent() {
        val events =
            listOf(event("a", true, 1, "x"), event("b", true, 2, "y"), event("c", false, 3, "x"))
        assertEquals(setOf("y"), lockedPackages(events))
    }

    @Test
    fun failedAndExpiredCommandsNeverTookEffect() {
        val events =
            listOf(
                event("a", true, 1),
                event("b", false, 2, status = CommandStatus.FAILED),
                event("c", false, 3, status = CommandStatus.EXPIRED),
            )
        assertEquals(setOf("app.one"), lockedPackages(events))
    }

    @Test
    fun aPendingCommandCountsAndAnUnstampedOneIsTheNewest() {
        val events =
            listOf(
                event("a", true, 5, status = CommandStatus.PENDING),
                event("b", false, null, status = CommandStatus.PENDING),
            )
        assertEquals(emptySet(), lockedPackages(events))
        assertEquals(setOf("app.one"), lockedPackages(events.take(1)))
    }

    @Test
    fun withoutAReportTheCommandsDecide() {
        val events = listOf(event("a", true, 1), event("b", true, 2, "x", CommandStatus.EXPIRED))
        assertEquals(lockedPackages(events), lockedState(null, events))
    }

    @Test
    fun aReportedLockSurvivesWhenItsCommandsExpired() {
        val events = listOf(event("a", true, 1, status = CommandStatus.EXPIRED))
        assertEquals(setOf("app.one"), lockedState(setOf("app.one"), events))
    }

    @Test
    fun pendingCommandsAreLaidOverTheReportOldestFirst() {
        val events =
            listOf(
                event("a", true, 3, "new", CommandStatus.PENDING),
                event("b", false, 1, "old", CommandStatus.PENDING),
                event("c", false, 2, "new", CommandStatus.PENDING),
                event("d", true, 4, "new", CommandStatus.PENDING),
            )
        assertEquals(setOf("keep", "new"), lockedState(setOf("keep", "old"), events))
    }

    @Test
    fun doneFailedAndExpiredCommandsDoNotChangeTheReport() {
        val events =
            listOf(
                event("a", false, 1, "x", CommandStatus.DONE),
                event("b", true, 2, "y", CommandStatus.DONE),
                event("c", true, 3, "z", CommandStatus.FAILED),
                event("d", false, 4, "x", CommandStatus.EXPIRED),
            )
        assertEquals(setOf("x"), lockedState(setOf("x"), events))
    }

    @Test
    fun anEmptyReportMeansNothingIsLocked() {
        assertEquals(emptySet(), lockedState(emptySet(), listOf(event("a", true, 1))))
    }

    @Test
    fun aSwitchedOffBlockIsStillReadWhenAllowed() {
        val data = mapOf("enabled" to false, "type" to "LIMIT", "name" to "Instagram", "limitMins" to 30L)
        assertNull(parseRule("b", data))
        assertNotNull(parseRuleAnyState("b", data))
        assertEquals("Instagram", parseRuleAnyState("b", data)?.name)
    }

    @Test
    fun anUnreadableBlockIsSkippedEitherWay() {
        assertNull(parseRuleAnyState("b", mapOf("enabled" to false, "type" to "LIMIT", "name" to "No limit")))
        assertNull(parseRuleAnyState("b", mapOf("type" to "NOPE", "name" to "x")))
    }
}
