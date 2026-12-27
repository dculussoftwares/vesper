package com.dculus.vesper.review

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.flow.first
import java.time.Instant
import javax.inject.Inject

/** The rating requests made so far. [lastAt] is null until the first one. */
internal data class ReviewRequests(
    val lastAt: Instant?,
    val count: Int,
)

/** Kept in the settings DataStore, on this phone only. */
internal class ReviewRequestStore
    @Inject
    constructor(
        private val store: DataStore<Preferences>,
    ) {
        suspend fun read(): ReviewRequests {
            val prefs = store.data.first()
            return ReviewRequests(prefs[LAST_AT]?.let(Instant::ofEpochMilli), prefs[COUNT] ?: 0)
        }

        suspend fun record(at: Instant) {
            store.edit { prefs ->
                prefs[LAST_AT] = at.toEpochMilli()
                prefs[COUNT] = (prefs[COUNT] ?: 0) + 1
            }
        }

        private companion object {
            val LAST_AT = longPreferencesKey("review.lastRequestAt")
            val COUNT = intPreferencesKey("review.requestCount")
        }
    }
