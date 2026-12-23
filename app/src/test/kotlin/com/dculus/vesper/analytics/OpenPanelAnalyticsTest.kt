package com.dculus.vesper.analytics

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.dculus.vesper.core.analytics.AnalyticsConsent
import com.dculus.vesper.core.analytics.AnalyticsEvents
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.joinAll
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
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OpenPanelAnalyticsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val trackJob = SupervisorJob()
    private val trackScope = CoroutineScope(trackJob + Dispatchers.IO)
    private val clock = Clock.fixed(Instant.parse("2026-12-03T10:00:00Z"), ZoneOffset.UTC)
    private var uploads = 0
    private val googleCalls = mutableListOf<String>()
    private val google =
        object : GoogleAnalytics {
            override fun start() {
                googleCalls += "start"
            }

            override fun stop() {
                googleCalls += "stop"
            }

            override fun log(
                event: String,
                properties: Map<String, Any?>,
            ) {
                googleCalls += event
            }
        }

    private val store by lazy {
        AnalyticsStore(
            PreferenceDataStoreFactory.create(scope = storeScope) { File(folder.root, "analytics.preferences_pb") },
            newId = { "install-1" },
        )
    }
    private val queue by lazy { EventQueue(File(folder.root, "queue.jsonl")) }
    private val analytics by lazy {
        OpenPanelAnalytics(
            store = store,
            queue = queue,
            scope = trackScope,
            clock = clock,
            osVersion = "15",
            superProperties = { mapOf(AnalyticsEvents.Props.APP_VERSION to "1.0", "signed_in" to true) },
            scheduleUpload = { uploads++ },
            google = google,
        )
    }

    @After
    fun tearDown() {
        trackScope.cancel()
        storeScope.cancel()
    }

    /** Waits for every launched track() to finish. */
    private suspend fun settle() = trackJob.children.toList().joinAll()

    private fun bodies(): List<JsonObject> =
        runBlocking { queue.peek(100) }.map { Json.parseToJsonElement(it).jsonObject["payload"]!!.jsonObject }

    private fun JsonObject.name() = this["name"]!!.jsonPrimitive.content

    private fun JsonObject.props() = this["properties"]!!.jsonObject

    @Test
    fun `nothing is queued before the person answers`() =
        runBlocking {
            assertEquals(AnalyticsConsent.UNDECIDED, analytics.consent.first())
            analytics.track("screen_view", mapOf("screen" to "Home"))
            settle()
            assertEquals(0, queue.size())
            assertEquals(0, uploads)
        }

    @Test
    fun `after yes events carry the install id and the shared properties`() =
        runBlocking {
            analytics.grant()
            analytics.track("block_created", mapOf("type" to "limit", "minutes" to 45, "dropped" to null))
            settle()
            val events = bodies()
            assertEquals(listOf(AnalyticsEvents.CONSENT_ACCEPTED, "block_created"), events.map { it.name() })
            val created = events[1]
            assertEquals("install-1", created["profileId"]!!.jsonPrimitive.content)
            val props = created.props()
            assertEquals("install-1", props["__deviceId"]!!.jsonPrimitive.content)
            assertEquals("limit", props["type"]!!.jsonPrimitive.content)
            assertEquals("45", props["minutes"]!!.jsonPrimitive.content)
            assertEquals("1.0", props["app_version"]!!.jsonPrimitive.content)
            assertEquals("Android", props["__os"]!!.jsonPrimitive.content)
            assertEquals("2026-12-03T10:00:00Z", props["__timestamp"]!!.jsonPrimitive.content)
            assertFalse("dropped" in props)
            assertTrue(uploads > 0)
        }

    @Test
    fun `no thanks sends one anonymous count and nothing after`() =
        runBlocking {
            analytics.decline()
            analytics.track("screen_view")
            settle()
            val events = bodies()
            assertEquals(listOf(AnalyticsEvents.CONSENT_DECLINED), events.map { it.name() })
            assertNull(events[0]["profileId"])
            assertFalse("__deviceId" in events[0].props())
            assertEquals(setOf("app_version", "__timestamp"), events[0].props().keys)
            assertEquals(AnalyticsConsent.DECLINED, analytics.consent.first())
        }

    @Test
    fun `turning it off drops what was not sent and forgets the id`() =
        runBlocking {
            analytics.grant()
            analytics.track("screen_view")
            settle()
            analytics.decline()
            val events = bodies()
            assertEquals(listOf(AnalyticsEvents.ANALYTICS_TURNED_OFF), events.map { it.name() })
            assertNull(events[0]["profileId"])
            // Saying yes again later counts as someone new.
            var next = 0
            val again =
                AnalyticsStore(
                    PreferenceDataStoreFactory.create(scope = storeScope) { File(folder.root, "other.preferences_pb") },
                    newId = { "id-${next++}" },
                )
            assertEquals("id-0", again.installId())
            assertEquals("id-0", again.installId())
            again.forgetInstallId()
            assertEquals("id-1", again.installId())
        }

    @Test
    fun `answering twice changes nothing`() =
        runBlocking {
            analytics.decline()
            analytics.decline()
            assertEquals(1, queue.size())
            analytics.grant()
            analytics.grant()
            settle()
            assertEquals(
                listOf(AnalyticsEvents.CONSENT_DECLINED, AnalyticsEvents.CONSENT_ACCEPTED),
                bodies().map { it.name() },
            )
        }

    @Test
    fun `after no an event already picked up for upload is not sent, the count is`() =
        runBlocking {
            analytics.grant()
            analytics.track("screen_view")
            settle()
            val captured = queue.peek(10)
            analytics.decline()
            val sent = mutableListOf<String>()
            val sender =
                EventSender { body ->
                    sent += body
                    SendResult.DONE
                }
            captured.forEach { assertEquals(SendResult.DONE, analytics.sendIfAllowed(it, sender)) }
            assertTrue(sent.isEmpty())
            queue.peek(10).forEach { analytics.sendIfAllowed(it, sender) }
            assertEquals(
                listOf(AnalyticsEvents.ANALYTICS_TURNED_OFF),
                sent.map {
                    Json
                        .parseToJsonElement(it)
                        .jsonObject["payload"]!!
                        .jsonObject
                        .name()
                },
            )
        }

    @Test
    fun `a no the process did not finish is finished before the next upload`() =
        runBlocking {
            analytics.grant()
            analytics.track("screen_view")
            settle()
            // The app died right after saving the answer.
            store.setConsent(AnalyticsConsent.DECLINED)
            analytics.finishRevocation()
            assertEquals(0, queue.size())
        }

    @Test
    fun `google gets nothing before yes and nothing after no`() =
        runBlocking {
            analytics.track("screen_view")
            settle()
            assertTrue(googleCalls.isEmpty())
            analytics.grant()
            analytics.track("screen_view")
            settle()
            analytics.decline()
            analytics.track("screen_view")
            settle()
            // The anonymous "turned off" count goes to OpenPanel only.
            assertEquals(listOf("start", AnalyticsEvents.CONSENT_ACCEPTED, "screen_view", "stop"), googleCalls)
        }

    @Test
    fun `a yes to the old consent text is asked again and keeps its id, an old no stays no`() =
        runBlocking {
            val old = PreferenceDataStoreFactory.create(scope = storeScope) { File(folder.root, "old.preferences_pb") }
            val oldStore = AnalyticsStore(old, newId = { "new-id" })
            old.edit {
                it[stringPreferencesKey("consent")] = AnalyticsConsent.GRANTED.name
                it[stringPreferencesKey("installId")] = "old-id"
            }
            assertEquals(AnalyticsConsent.UNDECIDED, oldStore.consent.first())
            val asked = OpenPanelAnalytics(oldStore, queue, trackScope, clock, "15", { emptyMap() }, {}, google)
            asked.finishRevocation()
            asked.track("screen_view")
            settle()
            assertEquals(0, queue.size())
            // Google is switched off, in case the yes to an older text had switched it on.
            assertEquals(listOf("stop"), googleCalls)
            asked.grant()
            assertEquals(AnalyticsConsent.GRANTED, oldStore.consent.first())
            assertEquals("old-id", oldStore.installId())

            old.edit {
                it.clear()
                it[stringPreferencesKey("consent")] = AnalyticsConsent.DECLINED.name
            }
            assertEquals(AnalyticsConsent.DECLINED, oldStore.consent.first())
        }

    @Test
    fun `at app start google matches the saved answer, even one that was interrupted`() =
        runBlocking {
            analytics.syncConsent()
            // The app died right after saving each answer, before Google was told.
            store.setConsent(AnalyticsConsent.GRANTED)
            analytics.syncConsent()
            store.setConsent(AnalyticsConsent.DECLINED)
            analytics.syncConsent()
            assertEquals(listOf("stop", "start", "stop"), googleCalls)
        }

    @Test
    fun `an answer that cannot be read keeps google off and does not crash the start`() =
        runBlocking {
            val broken =
                object : DataStore<Preferences> {
                    override val data = flow<Preferences> { throw IOException("unreadable") }

                    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) =
                        throw IOException("unreadable")
                }
            OpenPanelAnalytics(AnalyticsStore(broken), queue, trackScope, clock, "15", { emptyMap() }, {}, google)
                .syncConsent()
            assertEquals(listOf("stop"), googleCalls)
        }
}
