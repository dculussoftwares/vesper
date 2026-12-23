package com.dculus.vesper.analytics

import com.dculus.vesper.core.analytics.AnalyticsConsent
import com.dculus.vesper.core.analytics.AnalyticsEvents
import com.dculus.vesper.core.analytics.AnalyticsEvents.Props
import kotlinx.coroutines.flow.first
import timber.log.Timber
import java.io.IOException
import java.time.Clock
import java.time.LocalDate

/**
 * On app start, while sharing is on: queues `app_crash` for what went wrong in earlier runs, at most
 * [MAX_PER_DAY] a day and the same crash once a day. It goes to our own server only ([GoogleAnalyticsEvent]).
 */
class CrashReporter(
    private val records: CrashRecords,
    private val exits: ExitHistory,
    private val store: AnalyticsStore,
    private val analytics: OpenPanelAnalytics,
    private val clock: Clock,
) {
    @Suppress("TooGenericExceptionCaught") // see the last catch
    suspend fun report() {
        try {
            exits.remember()
            if (analytics.consent.first() != AnalyticsConsent.GRANTED) return
            val since = records.since() ?: return
            records.pending()?.let { send(it) }
            records.clearPending()
            exits.after(since).forEach {
                send(it.record)
                records.advance(it.time)
            }
        } catch (e: IOException) {
            Timber.w(e, "crash report failed")
        } catch (e: RuntimeException) {
            // Reporting a crash must never cause one at every start (the system calls above can throw).
            Timber.w(e, "crash report failed")
        }
    }

    private suspend fun send(record: CrashRecord) {
        val day = LocalDate.now(clock).toEpochDay()
        if (!store.countCrash(day, record.signature, MAX_PER_DAY)) return
        analytics.trackNow(
            AnalyticsEvents.APP_CRASH,
            mapOf(
                Props.KIND to record.kind,
                Props.EXCEPTION to record.exceptions.joinToString(",").ifEmpty { null },
                Props.FRAMES to record.frames.joinToString(";").ifEmpty { null },
                // The version that crashed, not the one sending: that is the mapping file that decodes it.
                Props.APP_VERSION to record.versionName,
                Props.VERSION_CODE to record.versionCode,
            ),
        )
    }

    private companion object {
        const val MAX_PER_DAY = 5
    }
}
