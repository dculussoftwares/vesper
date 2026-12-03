package com.dculus.vesper.core.analytics

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Anonymous product analytics. No usage event is sent until the person taps "Share anonymous stats" on the
 * consent screen; until then (and after "No thanks") every [track] call is dropped on the device.
 *
 * Rules for callers (the consent screen promises them):
 * - Never pass names, emails, typed text, uids, link codes or anything that identifies a person.
 * - Durations and counts go through [AnalyticsBuckets] so they are rounded, not exact.
 * - App package names are allowed only for apps the person put in a block, and for the daily top apps.
 */
interface Analytics {
    /** Records [event] with [properties] (String, Number or Boolean values; nulls are dropped). */
    fun track(
        event: String,
        properties: Map<String, Any?> = emptyMap(),
    )
}

/** The person's answer on the consent screen. */
enum class AnalyticsConsent {
    /** Not asked yet: the consent screen shows on the next app start. Nothing is sent. */
    UNDECIDED,

    /** "Share anonymous stats". */
    GRANTED,

    /** "No thanks", or turned off later in Account. Only the one anonymous "said no" count is sent. */
    DECLINED,
}

/** Reads and changes the consent. Bound in `:app`; Vesper Kids binds [NoAnalytics]. */
interface AnalyticsConsentController {
    val consent: Flow<AnalyticsConsent>

    /** Saves [AnalyticsConsent.GRANTED] and starts sending. */
    suspend fun grant()

    /**
     * Saves [AnalyticsConsent.DECLINED], drops anything not yet sent and forgets the install id. When the person
     * declines on the consent screen, one `consent_declined` event with no id goes out, so we know how many say no.
     */
    suspend fun decline()
}

/** Sends nothing, ever. Vesper Kids uses this: it runs on a child's phone. */
object NoAnalytics : Analytics, AnalyticsConsentController {
    override val consent: Flow<AnalyticsConsent> = flowOf(AnalyticsConsent.DECLINED)

    override fun track(
        event: String,
        properties: Map<String, Any?>,
    ) = Unit

    override suspend fun grant() = Unit

    override suspend fun decline() = Unit
}
