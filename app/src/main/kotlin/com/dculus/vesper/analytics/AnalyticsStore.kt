package com.dculus.vesper.analytics

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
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
    val consent: Flow<AnalyticsConsent> =
        store.data
            .map { prefs ->
                prefs[CONSENT]?.let { runCatching { AnalyticsConsent.valueOf(it) }.getOrNull() }
                    ?: AnalyticsConsent.UNDECIDED
            }.distinctUntilChanged()

    suspend fun setConsent(consent: AnalyticsConsent) {
        store.edit { it[CONSENT] = consent.name }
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

    private companion object {
        val CONSENT = stringPreferencesKey("consent")
        val INSTALL_ID = stringPreferencesKey("installId")
        val LAST_SUMMARY_DAY = longPreferencesKey("lastSummaryDay")
    }
}
