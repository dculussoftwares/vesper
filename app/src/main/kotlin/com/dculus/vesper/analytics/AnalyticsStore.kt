package com.dculus.vesper.analytics

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.dculus.vesper.core.analytics.AnalyticsConsent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

/**
 * The consent answer and the anonymous install id, in their own `analytics` DataStore (not `settings`, so a
 * local-data wipe or sign-out does not reset the answer).
 */
class AnalyticsStore(
    private val store: DataStore<Preferences>,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    /**
     * A "yes" counts only for the consent text it was given to: after [CONSENT_TEXT_VERSION] goes up, the person is
     * undecided again and is asked once more. A "no" stays a "no".
     */
    val consent: Flow<AnalyticsConsent> =
        store.data
            .map { prefs ->
                val saved = prefs[CONSENT]?.let { runCatching { AnalyticsConsent.valueOf(it) }.getOrNull() }
                val outdated = (prefs[CONSENT_VERSION] ?: 1) < CONSENT_TEXT_VERSION
                if (saved == null || (saved == AnalyticsConsent.GRANTED && outdated)) {
                    AnalyticsConsent.UNDECIDED
                } else {
                    saved
                }
            }.distinctUntilChanged()

    suspend fun setConsent(consent: AnalyticsConsent) {
        store.edit {
            it[CONSENT] = consent.name
            it[CONSENT_VERSION] = CONSENT_TEXT_VERSION
        }
    }

    /** A random id made the first time it is needed. It is not tied to the account, the device or Firebase. */
    suspend fun installId(): String {
        store.data.first()[INSTALL_ID]?.let { return it }
        var id = ""
        store.edit { prefs -> id = prefs[INSTALL_ID] ?: newId().also { prefs[INSTALL_ID] = it } }
        return id
    }

    /** Forgets the id: if the person opts in again later they count as someone new. */
    suspend fun forgetInstallId() {
        store.edit { it.remove(INSTALL_ID) }
    }

    /** The last local day (epoch day) whose daily summary was queued, or null. */
    suspend fun lastSummaryDay(): Long? = store.data.first()[LAST_SUMMARY_DAY]

    suspend fun setLastSummaryDay(epochDay: Long) {
        store.edit { it[LAST_SUMMARY_DAY] = epochDay }
    }

    /**
     * Counts the crash report [signature] towards [day]. False when it was already counted that day, or the day has
     * [max] reports.
     */
    suspend fun countCrash(
        day: Long,
        signature: String,
        max: Int,
    ): Boolean {
        var counted = false
        store.edit {
            val sent = if (it[CRASH_DAY] == day) it[CRASH_SIGNATURES].orEmpty() else emptySet()
            counted = sent.size < max && signature !in sent
            if (counted) {
                it[CRASH_DAY] = day
                it[CRASH_SIGNATURES] = sent + signature
            }
        }
        return counted
    }

    suspend fun forgetCrashes() {
        store.edit {
            it.remove(CRASH_DAY)
            it.remove(CRASH_SIGNATURES)
        }
    }

    internal companion object {
        /**
         * 1: OpenPanel only. 2: Google Analytics too. 3: crash reports. Raise it when the consent screen promises
         * something new.
         */
        const val CONSENT_TEXT_VERSION = 3
        private val CRASH_DAY = longPreferencesKey("crashDay")
        private val CRASH_SIGNATURES = stringSetPreferencesKey("crashSignatures")
        private val CONSENT_VERSION = intPreferencesKey("consentVersion")
        private val CONSENT = stringPreferencesKey("consent")
        private val INSTALL_ID = stringPreferencesKey("installId")
        private val LAST_SUMMARY_DAY = longPreferencesKey("lastSummaryDay")
    }
}
