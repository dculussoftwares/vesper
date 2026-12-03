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
import java.time.Clock

/**
 * The app's [Analytics]: queues events on the phone and lets [scheduleUpload] send them, but only while the consent
 * is [AnalyticsConsent.GRANTED]. Undecided and declined drop every event before it is written anywhere.
 */
class OpenPanelAnalytics(
    private val store: AnalyticsStore,
    private val queue: EventQueue,
    private val scope: CoroutineScope,
    private val clock: Clock,
    private val osVersion: String,
    private val superProperties: suspend () -> Map<String, Any?>,
    private val scheduleUpload: () -> Unit,
) : Analytics,
    AnalyticsConsentController {
    /** Keeps a consent change and the events around it in order. */
    private val mutex = Mutex()

    override val consent: Flow<AnalyticsConsent> = store.consent

    override fun track(
        event: String,
        properties: Map<String, Any?>,
    ) {
        val at = clock.instant()
        scope.launch {
            val queued =
                mutex.withLock {
                    if (store.consent.first() != AnalyticsConsent.GRANTED) return@withLock false
                    val body =
                        OpenPanelPayload.track(
                            event,
                            superProperties() + properties,
                            store.installId(),
                            at,
                            osVersion,
                        )
                    queue.add(body)
                    true
                }
            if (queued) scheduleUpload()
        }
    }

    override suspend fun grant() {
        mutex.withLock {
            if (store.consent.first() == AnalyticsConsent.GRANTED) return
            store.setConsent(AnalyticsConsent.GRANTED)
        }
        track(AnalyticsEvents.CONSENT_ACCEPTED)
    }

    override suspend fun decline() {
        mutex.withLock {
            val before = store.consent.first()
            if (before == AnalyticsConsent.DECLINED) return
            store.setConsent(AnalyticsConsent.DECLINED)
            queue.clear()
            store.forgetInstallId()
            // The one thing a "no" sends: an anonymous count, with the app version and nothing else.
            val event =
                if (before ==
                    AnalyticsConsent.GRANTED
                ) {
                    AnalyticsEvents.ANALYTICS_TURNED_OFF
                } else {
                    AnalyticsEvents.CONSENT_DECLINED
                }
            val version = superProperties()[AnalyticsEvents.Props.APP_VERSION]
            queue.add(
                OpenPanelPayload.track(
                    event,
                    mapOf(AnalyticsEvents.Props.APP_VERSION to version),
                    installId = null,
                    at = clock.instant(),
                    osVersion = osVersion,
                ),
            )
        }
        scheduleUpload()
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
