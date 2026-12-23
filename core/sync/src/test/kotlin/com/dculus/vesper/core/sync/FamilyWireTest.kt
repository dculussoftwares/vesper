package com.dculus.vesper.core.sync

import com.dculus.vesper.core.model.Bedtime
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.FamilyLimits
import com.dculus.vesper.core.model.TimeRange
import org.junit.Test
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FamilyWireTest {
    private val bedtime = Bedtime(TimeRange.parse("21:00–07:00"), DaysOfWeek.WEEKDAYS)

    @Test
    fun readsWhatItWrites() {
        val wire = mapOf("dailyMins" to 120L, "bedtime" to bedtimeWire(bedtime), "updatedAt" to 1)
        assertEquals(mapOf("start" to "21:00", "end" to "07:00", "days" to 31), bedtimeWire(bedtime))
        assertEquals(FamilyLimits(120, bedtime), parseFamilyLimits(wire))
    }

    @Test
    fun aMissingOrUnknownFieldOnlySwitchesThatPartOff() {
        assertEquals(FamilyLimits(), parseFamilyLimits(emptyMap()))
        assertEquals(FamilyLimits(dailyMins = 30), parseFamilyLimits(mapOf("dailyMins" to 30, "somethingNew" to true)))
        assertEquals(FamilyLimits(bedtime = bedtime), parseFamilyLimits(mapOf("bedtime" to bedtimeWire(bedtime))))
        listOf(29, 721, 60.5, "60").forEach {
            assertNull(parseFamilyLimits(mapOf("dailyMins" to it)).dailyMins, "dailyMins $it")
        }
    }

    @Test
    fun aBadBedtimeIsIgnored() {
        val good = bedtimeWire(bedtime)
        listOf(
            good - "start",
            good - "days",
            good + ("end" to "24:00"),
            good + ("end" to "7:00"),
            good + ("end" to "21:00"),
            good + ("days" to 0),
            good + ("days" to 128),
        ).forEach { assertNull(parseFamilyLimits(mapOf("bedtime" to it)).bedtime, "$it") }
    }

    @Test
    fun bonusTimeRoundTrips() {
        val total = RemoteCommand.BonusTime(30)
        val app = RemoteCommand.BonusTime(15, "a.b")
        assertEquals(mapOf("mins" to 30), total.payload())
        assertEquals(total, parseCommand("BONUS_TIME", total.payload()))
        assertEquals(app, parseCommand("BONUS_TIME", app.payload()))
    }

    @Test
    fun aBadBonusIsNotACommand() {
        listOf(
            emptyMap<String, Any?>(),
            mapOf("mins" to 0),
            mapOf("mins" to 121),
            mapOf("mins" to 15, "pkg" to ""),
            mapOf("mins" to 15, "pkg" to 3),
        ).forEach { assertNull(parseCommand("BONUS_TIME", it), "$it") }
        assertNull(bonusFrom(mapOf("mins" to 999), Instant.EPOCH, CommandStatus.DONE))
    }
}
