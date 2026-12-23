package com.dculus.vesper.analytics

import android.app.ActivityManager.RunningAppProcessInfo
import android.app.ApplicationExitInfo
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.dculus.vesper.core.analytics.AnalyticsEvents
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CrashReportTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = Clock.fixed(Instant.parse("2026-12-23T10:00:00Z"), ZoneOffset.UTC)
    private val dir by lazy { File(folder.root, "analytics") }
    private val records by lazy { CrashRecords(dir, "1.2.0", 12) }
    private val store by lazy {
        AnalyticsStore(
            PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "analytics.preferences_pb") },
        )
    }
    private val queue by lazy { EventQueue(File(folder.root, "queue.jsonl")) }
    private val analytics by lazy {
        OpenPanelAnalytics(
            store = store,
            queue = queue,
            scope = scope,
            clock = clock,
            osVersion = "15",
            superProperties = { mapOf(AnalyticsEvents.Props.APP_VERSION to "1.3.0") },
            scheduleUpload = {},
            crashes = records,
        )
    }
    private var exits = emptyList<ProcessExit>()
    private val history =
        object : ExitHistory {
            override fun remember() = Unit

            override fun after(time: Long) = exits.filter { it.time > time }
        }
    private val reporter by lazy { CrashReporter(records, history, store, analytics, clock) }

    @After
    fun tearDown() = scope.cancel()

    private fun error(
        line: Int = 7,
        message: String = "com.secret.app typed text",
    ): Throwable {
        val cause = IllegalArgumentException(message)
        cause.stackTrace =
            arrayOf(
                StackTraceElement("java.util.ArrayList", "get", "ArrayList.java", 1),
                StackTraceElement("com.dculus.vesper.core.Blocks", "save", "Blocks.kt", line),
            )
        return IllegalStateException(message, cause).also {
            it.stackTrace = arrayOf(StackTraceElement("com.dculus.vesper.MainActivity", "onCreate", "M.kt", 3))
        }
    }

    private fun crashes(): List<JsonObject> =
        runBlocking { queue.peek(100) }
            .map { Json.parseToJsonElement(it).jsonObject["payload"]!!.jsonObject }
            .filter { it["name"]!!.jsonPrimitive.content == AnalyticsEvents.APP_CRASH }
            .map { it["properties"]!!.jsonObject }

    private fun JsonObject.text(key: String) = this[key]?.jsonPrimitive?.content

    private fun exit(
        time: Long,
        kind: CrashKind,
    ) = ProcessExit(time, CrashRecord(kind, emptyList(), emptyList(), "1.1.0", 11))

    @Test
    fun `nothing is written before a yes`() =
        runBlocking {
            analytics.syncConsent()
            records.record(error())
            assertTrue(dir.listFiles().orEmpty().isEmpty())
            exits = listOf(exit(clock.millis() + 1, CrashKind.ANR))
            reporter.report()
            assertEquals(0, queue.size())
        }

    @Test
    fun `a crash is sent on the next start with class names and our frames, never the message`() =
        runBlocking {
            analytics.grant()
            records.record(error())
            val written = dir.listFiles().orEmpty().joinToString { it.readText() }
            assertFalse("secret" in written)
            reporter.report()
            val crash = crashes().single()
            assertEquals("crash", crash.text("kind"))
            assertEquals("java.lang.IllegalStateException,java.lang.IllegalArgumentException", crash.text("exception"))
            assertEquals(
                "com.dculus.vesper.core.Blocks.save(SourceFile:7);" +
                    "com.dculus.vesper.MainActivity.onCreate(SourceFile:3)",
                crash.text("frames"),
            )
            assertEquals("1.2.0", crash.text("app_version"))
            assertEquals("12", crash.text("version_code"))
            assertFalse(queue.peek(100).any { "secret" in it })
            assertNull(records.pending())
        }

    @Test
    fun `turning stats off deletes the record and stops recording`() =
        runBlocking {
            analytics.grant()
            records.record(error())
            analytics.decline()
            assertNull(records.pending())
            records.record(error())
            assertTrue(dir.listFiles().orEmpty().isEmpty())
            // A later yes starts clean.
            analytics.grant()
            reporter.report()
            assertTrue(crashes().isEmpty())
        }

    @Test
    fun `an interrupted no is finished at the next start`() =
        runBlocking {
            analytics.grant()
            records.record(error())
            store.setConsent(com.dculus.vesper.core.analytics.AnalyticsConsent.DECLINED)
            analytics.syncConsent()
            assertTrue(dir.listFiles().orEmpty().isEmpty())
        }

    @Test
    fun `the same crash once a day and at most five a day`() =
        runBlocking {
            analytics.grant()
            repeat(2) {
                records.record(error())
                reporter.report()
            }
            assertEquals(1, crashes().size)
            (8..20).forEach {
                records.record(error(line = it))
                reporter.report()
            }
            assertEquals(5, crashes().size)
            assertTrue(store.countCrash(day = 1, signature = "next day", max = 5))
        }

    @Test
    fun `exits after the yes are reported once, without counting java crashes again`() =
        runBlocking {
            analytics.grant()
            val now = clock.millis()
            exits = listOf(exit(now - 1, CrashKind.NATIVE), exit(now + 1, CrashKind.LOW_MEMORY))
            reporter.report()
            reporter.report()
            val crash = crashes().single()
            assertEquals("low_memory", crash.text("kind"))
            assertEquals("1.1.0", crash.text("app_version"))
            assertNull(crash.text("exception"))
            assertNull(ProcessExits.kind(ApplicationExitInfo.REASON_CRASH, RunningAppProcessInfo.IMPORTANCE_FOREGROUND))
        }

    @Test
    fun `a low memory kill of a cached process is not a problem`() {
        val reason = ApplicationExitInfo.REASON_LOW_MEMORY
        assertNull(ProcessExits.kind(reason, RunningAppProcessInfo.IMPORTANCE_CACHED))
        assertEquals(CrashKind.LOW_MEMORY, ProcessExits.kind(reason, RunningAppProcessInfo.IMPORTANCE_SERVICE))
    }

    @Test
    fun `an ANR trace gives only our main thread frames`() {
        val trace =
            """
            Cmd line: com.dculus.vesper
            "Signal Catcher" daemon prio=10 tid=2
              at com.dculus.vesper.Other.run(SourceFile:1)

            "main" prio=5 tid=1 Sleeping
              | group="main" sCount=1
              at java.lang.Thread.sleep(Native method)
              - waiting on <0x1> (a java.lang.Object) held by com.secret.app
              at com.dculus.vesper.a.b(SourceFile:42)
              at com.dculus.vesper.MainActivity.onCreate(SourceFile)

            "worker" prio=5 tid=3
              at com.dculus.vesper.Worker.run(SourceFile:9)
            """.trimIndent()
        assertEquals(
            listOf(
                "com.dculus.vesper.a.b(SourceFile:42)",
                "com.dculus.vesper.MainActivity.onCreate(SourceFile:0)",
            ),
            ProcessExits.mainThreadFrames(trace.lineSequence()),
        )
    }

    @Test
    fun `the handler records, then hands on to the one before it, even without consent`() {
        val original = Thread.getDefaultUncaughtExceptionHandler()
        val handled = mutableListOf<Throwable>()
        try {
            Thread.setDefaultUncaughtExceptionHandler { _, e -> handled += e }
            records.install()
            val handler = Thread.getDefaultUncaughtExceptionHandler()!!
            val first = error()
            handler.uncaughtException(Thread.currentThread(), first)
            assertNull(records.pending())
            records.allow(clock.millis())
            val second = error(line = 8)
            handler.uncaughtException(Thread.currentThread(), second)
            assertEquals(listOf(first, second), handled)
            assertEquals(CrashKind.CRASH, records.pending()?.kind)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(original)
        }
    }

    @Test
    fun `crash reports never go to Google`() {
        assertNull(GoogleAnalyticsEvent.params(AnalyticsEvents.APP_CRASH, mapOf("kind" to CrashKind.CRASH)))
    }
}
