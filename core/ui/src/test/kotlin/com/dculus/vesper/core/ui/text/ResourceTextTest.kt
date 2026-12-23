package com.dculus.vesper.core.ui.text

import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.dculus.vesper.core.model.BlockDraft
import com.dculus.vesper.core.model.BlockSummary
import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.LimitPeriod
import com.dculus.vesper.core.model.TimeRange
import com.dculus.vesper.core.model.daysText
import com.dculus.vesper.core.model.generatedBlockName
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

/** The English the app showed when this text was built in Kotlin. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-rUS")
class ResourceTextTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val res = context.resources

    private val two = listOf("Instagram", "YouTube")
    private val four = listOf("Instagram", "YouTube", "Reddit", "X")

    private fun use24HourClock() {
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "24")
    }

    @Test
    fun usageDurations() {
        val expected =
            mapOf(0 to "0m", 41 to "41m", 59 to "59m", 60 to "1h 0m", 61 to "1h 1m", 147 to "2h 27m", 480 to "8h 0m")
        expected.forEach { (mins, text) -> assertEquals(text, res.usageDuration(mins)) }
    }

    @Test
    fun ruleDurations() {
        val expected =
            mapOf(1 to "1 min", 59 to "59 min", 60 to "1h", 90 to "1h 30m", 480 to "8h", 495 to "8h 15m")
        expected.forEach { (mins, text) -> assertEquals(text, res.ruleDuration(mins)) }
    }

    @Test
    fun shortDurations() {
        val expected = mapOf(0 to "0m", 15 to "15m", 30 to "30m", 60 to "1h", 61 to "1h1", 90 to "1h30", 480 to "8h")
        expected.forEach { (mins, text) -> assertEquals(text, res.shortDuration(mins)) }
    }

    @Test
    fun spacedDurations() {
        val expected = mapOf(0 to "0 min", 45 to "45 min", 60 to "1 h", 61 to "1 h 1 min", 90 to "1 h 30 min")
        expected.forEach { (mins, text) -> assertEquals(text, res.spacedDuration(mins)) }
    }

    @Test
    fun days() {
        val some = DaysOfWeek.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY)
        val all = listOf(DaysOfWeek.ALL, DaysOfWeek.WEEKDAYS, DaysOfWeek.WEEKENDS, DaysOfWeek.NONE, some)
        assertEquals(
            listOf("every day", "Mon–Fri", "weekends", "no days", "Mon, Wed"),
            all.map { res.daysInSentence(daysText(it)) },
        )
        assertEquals(
            listOf("Every day", "Mon–Fri", "Sat–Sun", "No days", "Mon, Wed"),
            all.map { res.daysTitle(daysText(it)) },
        )
    }

    @Test
    fun timesFollowTheClockSetting() {
        val range = TimeRange.parse("09:00–17:00")
        assertEquals("9:00 AM–5:00 PM", context.formatTimeRange(range))
        assertEquals("12:30 PM", context.formatTime(LocalTime.of(12, 30)))
        assertEquals("12:00 AM", context.formatStoredTime("00:00"))
        assertEquals("soon", context.formatStoredTime("soon"))
        use24HourClock()
        assertEquals("09:00–17:00", context.formatTimeRange(range))
    }

    @Test
    fun aDatePatternThatCannotBeReadFallsBackToTheLocales() {
        val date = LocalDate.of(2026, 10, 18)
        assertEquals("18 Oct", formatDate(date, "d MMM", "dMMM", Locale.US))
        assertEquals("Oct 18", formatDate(date, "d \u00F6f MMM", "dMMM", Locale.US))
    }

    private fun sentence(
        type: BlockType,
        apps: List<String> = two,
        change: BlockDraft.() -> BlockDraft = { this },
    ): String = context.blockSentence(BlockSummary.sentence(BlockDraft(type = type).change(), apps))

    @Test
    fun summarySentences() {
        assertEquals(
            "Instagram and YouTube can be used 45 min a day, every day. After that they lock until midnight.",
            sentence(BlockType.LIMIT) { copy(mins = 45, days = DaysOfWeek.ALL) },
        )
        assertEquals(
            "Instagram can be used 1h 30m a day, Mon–Fri. After that they lock until midnight.",
            sentence(BlockType.LIMIT, listOf("Instagram")) { copy(mins = 90) },
        )
        assertEquals(
            "Instagram and YouTube can be used 15 min an hour, Mon–Fri. After that they lock until the next hour.",
            sentence(BlockType.LIMIT) { copy(mins = 15, period = LimitPeriod.HOURLY) },
        )
        assertEquals(
            "Open Instagram, YouTube and 1 more for 10 min, then they lock for 30 min. This repeats weekends.",
            sentence(BlockType.CYCLE, four.take(3)) { copy(days = DaysOfWeek.WEEKENDS) },
        )
        assertEquals(
            "Instagram and YouTube are blocked from 10:00 PM to 7:00 AM, Mon, Tue.",
            sentence(BlockType.SCHEDULE) {
                copy(
                    range = TimeRange.parse("22:00–07:00"),
                    days = DaysOfWeek.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY),
                )
            },
        )
        assertEquals("These apps are blocked for the next 1h.", sentence(BlockType.NOW, emptyList()))
        assertEquals(
            "A 10 sec pause shows each time you open Instagram, YouTube and 2 more, Mon–Fri.",
            sentence(BlockType.PAUSE, four),
        )
    }

    @Test
    fun categoriesStandForTheAppsOfASentence() {
        val sentence = BlockSummary.sentence(BlockDraft(type = BlockType.NOW, now = 45), emptyList())
        assertEquals("Social apps are blocked for the next 45 min.", context.blockSentence(sentence, "Social apps"))
    }

    @Test
    fun generatedNamesAreShownInTheViewersWords() {
        BlockType.entries.forEach {
            assertEquals(generatedBlockName(it), res.blockDisplayName(generatedBlockName(it)))
        }
        assertEquals("Homework", res.blockDisplayName("Homework"))
    }

    @Test
    fun listsAreJoinedWithTheResourceSeparator() {
        assertEquals("", res.commaList(emptyList()))
        assertEquals("Instagram, YouTube, Reddit, X", res.commaList(four))
    }
}
