package com.dculus.vesper.analytics

import com.dculus.vesper.core.analytics.Analytics
import com.dculus.vesper.core.analytics.AnalyticsConsent
import com.dculus.vesper.core.analytics.AnalyticsConsentController
import com.dculus.vesper.core.analytics.AnalyticsEvents
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.io.IOException
import java.time.Clock
import java.time.Instant

/**
 * The app's [Analytics]: queues events on the phone and lets [scheduleUpload] send them, but only while the consent
 * is [AnalyticsConsent.GRANTED]. Undecided and declined drop every event before it is written anywhere.
 *
 * One lock orders consent changes, queue writes and sends: once [decline] returns, no event captured before it can
 * still go out, even one that was in the middle of an upload ([sendIfAllowed]).
 *
 * The same events, without app names, also go to [google] under the same consent.
 */
class OpenPanelAnalytics(
    private val store: AnalyticsStore,
    private val queue: EventQueue,
    private val scope: CoroutineScope,
    private val clock: Clock,
    private val osVersion: String,
    private val superProperties: suspend () -> Map<String, Any?>,
    private val scheduleUpload: () -> Unit,
    private val google: GoogleAnalytics = NoGoogleAnalytics,
) : Analytics,
    AnalyticsConsentController {
    private val mutex = Mutex()

    override val consent: Flow<AnalyticsConsent> = store.consent

    override fun track(
        event: String,
        properties: Map<String, Any?>,
    ) {
        val at = clock.instant()
        scope.launch { if (contained { enqueue(event, properties, at) } == true) scheduleUpload() }
    }

    override suspend fun grant() {
        val granted =
            mutex.withLock {
                if (store.consent.first() == AnalyticsConsent.GRANTED) return@withLock false
                store.setConsent(AnalyticsConsent.GRANTED)
                google.start()
                true
            }
        // Awaited, so the acceptance is the first event of this install id.
        if (granted && enqueue(AnalyticsEvents.CONSENT_ACCEPTED, emptyMap(), clock.instant())) scheduleUpload()
    }

    override suspend fun decline() {
        val queued =
            mutex.withLock {
                val before = store.consent.first()
                if (before == AnalyticsConsent.DECLINED) return@withLock false
                store.setConsent(AnalyticsConsent.DECLINED)
                google.stop()
                contained { dropPersonalEvents() }
                // The one thing a "no" sends: an anonymous count, with the app version and nothing else.
                val event =
                    if (before == AnalyticsConsent.GRANTED) {
                        AnalyticsEvents.ANALYTICS_TURNED_OFF
                    } else {
                        AnalyticsEvents.CONSENT_DECLINED
                    }
                val version = superProperties()[AnalyticsEvents.Props.APP_VERSION]
                contained {
                    queue.add(
                        OpenPanelPayload.track(
                            event,
                            mapOf(AnalyticsEvents.Props.APP_VERSION to version),
                            installId = null,
                            at = clock.instant(),
                            osVersion = osVersion,
                        ),
                    )
                } != null
            }
        if (queued) scheduleUpload()
    }

    /**
     * Finishes a "no" that the process did not live to complete (the consent was saved, the queue or the id were not):
     * the uploader calls it before every run.
     */
    suspend fun finishRevocation() =
        mutex.withLock {
            val consent = store.consent.first()
            if (consent != AnalyticsConsent.GRANTED) google.stop()
            // Undecided is not a "no": someone asked again about a new consent text keeps their id until they answer.
            if (consent == AnalyticsConsent.DECLINED) dropPersonalEvents()
        }

    /**
     * Makes Google's switch match the saved answer; call it on every app start. The SDK remembers its switch on its
     * own, so it can be wrong after an answer the process did not live to finish, or after a new consent text.
     */
    suspend fun syncGoogle() =
        mutex.withLock {
            // An answer that cannot be read counts as "not yes".
            val consent = contained { store.consent.first() }
            if (consent == AnalyticsConsent.GRANTED) google.start() else google.stop()
        }

    /** Sends [body] unless sharing is off and it is not an anonymous count; a dropped event counts as done. */
    suspend fun sendIfAllowed(
        body: String,
        sender: EventSender,
    ): SendResult =
        mutex.withLock {
            val allowed = store.consent.first() == AnalyticsConsent.GRANTED || OpenPanelPayload.isAnonymous(body)
            if (allowed) sender.send(body) else SendResult.DONE
        }

    private suspend fun enqueue(
        event: String,
        properties: Map<String, Any?>,
        at: Instant,
    ): Boolean =
        mutex.withLock {
            if (store.consent.first() != AnalyticsConsent.GRANTED) return@withLock false
            val all = superProperties() + properties
            google.log(event, all)
            contained { queue.add(OpenPanelPayload.track(event, all, store.installId(), at, osVersion)) } != null
        }

    private suspend fun dropPersonalEvents() {
        queue.retain(OpenPanelPayload::isAnonymous)
        store.forgetInstallId()
    }

    /** Stats are optional: a full or broken disk must never crash the app, so storage errors only drop the event. */
    private suspend fun <T> contained(block: suspend () -> T): T? =
        try {
            block()
        } catch (e: IOException) {
            Timber.w(e, "analytics storage failed")
            null
        }
}

/** Sends queued events oldest first. Returns false when some must wait for a retry. */
object AnalyticsUploader {
    private const val BATCH = 20

    suspend fun flush(
        queue: EventQueue,
        sender: EventSender,
    ): Boolean {
        while (true) {
            val batch = queue.peek(BATCH)
            if (batch.isEmpty()) return true
            val sent = mutableListOf<String>()
            for (body in batch) {
                if (sender.send(body) == SendResult.RETRY) {
                    queue.remove(sent)
                    return false
                }
                sent += body
            }
            queue.remove(sent)
        }
    }
}
