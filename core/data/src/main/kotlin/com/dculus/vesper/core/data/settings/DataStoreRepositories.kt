package com.dculus.vesper.core.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.dculus.vesper.core.data.repository.BreakRepository
import com.dculus.vesper.core.data.repository.EmergencyUnlockRepository
import com.dculus.vesper.core.data.repository.SettingsRepository
import com.dculus.vesper.core.model.AppSettings
import com.dculus.vesper.core.model.BreakSession
import com.dculus.vesper.core.model.DEFAULT_SCREEN_TIME_GOAL_MINS
import com.dculus.vesper.core.model.EmergencyRequest
import com.dculus.vesper.core.model.FocusSession
import com.dculus.vesper.core.model.Strictness
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.Instant
import javax.inject.Inject

private object Keys {
    val onboardingComplete = booleanPreferencesKey("onboardingComplete")
    val accountSkipped = booleanPreferencesKey("accountSkipped")
    val accessibilityConsentAt = longPreferencesKey("accessibilityConsentAt")
    val usageWarningGlow = booleanPreferencesKey("usageWarningGlow")
    val appStartTimer = booleanPreferencesKey("appStartTimer")
    val breakStartedAt = longPreferencesKey("breakSession.startedAt")
    val breakEndsAt = longPreferencesKey("breakSession.endsAt")
    val breakLengthMins = intPreferencesKey("breakSession.lengthMins")
    val breakStrictness = stringPreferencesKey("breakSession.strictness")
    val lastBreakStrictness = stringPreferencesKey("lastBreakStrictness")
    val emergencySubject = stringPreferencesKey("emergency.subject")
    val emergencyStartedElapsed = longPreferencesKey("emergency.startedElapsed")
    val emergencyBootCount = intPreferencesKey("emergency.bootCount")
    val focusStartedAt = longPreferencesKey("focusSession.startedAt")
    val focusEndsAt = longPreferencesKey("focusSession.endsAt")
    val focusLengthMins = intPreferencesKey("focusSession.lengthMins")
    val allLocked = booleanPreferencesKey("allLocked")
    val screenTimeGoalMins = intPreferencesKey("screenTimeGoalMins")
    val alwaysAllowedApps = stringSetPreferencesKey("alwaysAllowedApps")
}

/** An unknown or missing name (never written by this app) reads as off. */
private fun Preferences.strictness(key: Preferences.Key<String>): Strictness =
    Strictness.entries.firstOrNull { it.name == this[key] } ?: Strictness.OFF

/** A session is only present when all three of its fields are stored. */
private fun <T> Preferences.session(
    startedAt: Preferences.Key<Long>,
    endsAt: Preferences.Key<Long>,
    lengthMins: Preferences.Key<Int>,
    build: (Instant, Instant, Int) -> T,
): T? {
    val start = this[startedAt]
    val end = this[endsAt]
    val mins = this[lengthMins]
    return if (start == null || end == null || mins == null) {
        null
    } else {
        build(Instant.ofEpochMilli(start), Instant.ofEpochMilli(end), mins)
    }
}

internal class DataStoreSettingsRepository
    @Inject
    constructor(
        private val store: DataStore<Preferences>,
    ) : SettingsRepository {
        override val settings: Flow<AppSettings> =
            store.data
                .map { prefs ->
                    AppSettings(
                        onboardingComplete = prefs[Keys.onboardingComplete] ?: false,
                        accountSkipped = prefs[Keys.accountSkipped] ?: false,
                        focusSession = prefs.focusSession(),
                        allLocked = prefs[Keys.allLocked] ?: false,
                        accessibilityConsentAt = prefs[Keys.accessibilityConsentAt]?.let(Instant::ofEpochMilli),
                        usageWarningGlow = prefs[Keys.usageWarningGlow] ?: true,
                        appStartTimer = prefs[Keys.appStartTimer] ?: true,
                    )
                }.distinctUntilChanged()

        override val screenTimeGoalMins: Flow<Int> =
            store.data.map { it[Keys.screenTimeGoalMins] ?: DEFAULT_SCREEN_TIME_GOAL_MINS }.distinctUntilChanged()

        override val alwaysAllowedApps: Flow<Set<String>> =
            store.data.map { it[Keys.alwaysAllowedApps] ?: emptySet() }.distinctUntilChanged()

        override suspend fun setOnboardingComplete(complete: Boolean) {
            store.edit { it[Keys.onboardingComplete] = complete }
        }

        override suspend fun setAccountSkipped(skipped: Boolean) {
            store.edit { it[Keys.accountSkipped] = skipped }
        }

        override suspend fun setFocusSession(session: FocusSession?) {
            store.edit { prefs ->
                if (session == null) {
                    prefs.remove(Keys.focusStartedAt)
                    prefs.remove(Keys.focusEndsAt)
                    prefs.remove(Keys.focusLengthMins)
                } else {
                    prefs[Keys.focusStartedAt] = session.startedAt.toEpochMilli()
                    prefs[Keys.focusEndsAt] = session.endsAt.toEpochMilli()
                    prefs[Keys.focusLengthMins] = session.lengthMins
                }
            }
        }

        override suspend fun setAllLocked(locked: Boolean) {
            store.edit { prefs ->
                if (locked) prefs[Keys.allLocked] = true else prefs.remove(Keys.allLocked)
            }
        }

        override suspend fun setAccessibilityConsentAt(at: Instant?) {
            store.edit { prefs ->
                if (at == null) {
                    prefs.remove(Keys.accessibilityConsentAt)
                } else {
                    prefs[Keys.accessibilityConsentAt] = at.toEpochMilli()
                }
            }
        }

        override suspend fun setUsageWarningGlow(enabled: Boolean) {
            store.edit { it[Keys.usageWarningGlow] = enabled }
        }

        override suspend fun setAppStartTimer(enabled: Boolean) {
            store.edit { it[Keys.appStartTimer] = enabled }
        }

        override suspend fun setScreenTimeGoalMins(mins: Int) {
            require(mins > 0) { "mins must be positive" }
            store.edit { it[Keys.screenTimeGoalMins] = mins }
        }

        override suspend fun setAppAlwaysAllowed(
            pkg: String,
            allowed: Boolean,
        ) {
            store.edit { prefs ->
                val apps = prefs[Keys.alwaysAllowedApps] ?: emptySet()
                prefs[Keys.alwaysAllowedApps] = if (allowed) apps + pkg else apps - pkg
            }
        }

        private fun Preferences.focusSession(): FocusSession? =
            session(Keys.focusStartedAt, Keys.focusEndsAt, Keys.focusLengthMins, ::FocusSession)
    }

internal class DataStoreBreakRepository
    @Inject
    constructor(
        private val store: DataStore<Preferences>,
        private val clock: Clock,
    ) : BreakRepository {
        override fun observe(): Flow<BreakSession?> =
            store.data
                .map { prefs ->
                    prefs.session(Keys.breakStartedAt, Keys.breakEndsAt, Keys.breakLengthMins) { start, end, mins ->
                        BreakSession(start, end, mins, prefs.strictness(Keys.breakStrictness))
                    }
                }.distinctUntilChanged()

        override val lastStrictness: Flow<Strictness> =
            store.data.map { it.strictness(Keys.lastBreakStrictness) }.distinctUntilChanged()

        override suspend fun start(
            mins: Int,
            strictness: Strictness,
        ) {
            require(mins > 0) { "mins must be positive" }
            val now = clock.instant()
            store.edit { prefs ->
                prefs[Keys.breakStartedAt] = now.toEpochMilli()
                prefs[Keys.breakEndsAt] = now.plusSeconds(mins * SECONDS_PER_MINUTE).toEpochMilli()
                prefs[Keys.breakLengthMins] = mins
                prefs[Keys.breakStrictness] = strictness.name
                prefs[Keys.lastBreakStrictness] = strictness.name
            }
        }

        override suspend fun end() {
            store.edit { prefs ->
                prefs.remove(Keys.breakStartedAt)
                prefs.remove(Keys.breakEndsAt)
                prefs.remove(Keys.breakLengthMins)
                prefs.remove(Keys.breakStrictness)
            }
        }

        private companion object {
            const val SECONDS_PER_MINUTE = 60L
        }
    }

internal class DataStoreEmergencyUnlockRepository
    @Inject
    constructor(
        private val store: DataStore<Preferences>,
    ) : EmergencyUnlockRepository {
        override fun observe(): Flow<EmergencyRequest?> =
            store.data
                .map { prefs ->
                    val subject = prefs[Keys.emergencySubject]
                    val started = prefs[Keys.emergencyStartedElapsed]
                    val boot = prefs[Keys.emergencyBootCount]
                    if (subject == null || started == null || boot == null) {
                        null
                    } else {
                        EmergencyRequest(subject, started, boot)
                    }
                }.distinctUntilChanged()

        override suspend fun start(request: EmergencyRequest) {
            store.edit { prefs ->
                prefs[Keys.emergencySubject] = request.subject
                prefs[Keys.emergencyStartedElapsed] = request.startedElapsedMs
                prefs[Keys.emergencyBootCount] = request.bootCount
            }
        }

        override suspend fun clear() {
            store.edit { prefs ->
                prefs.remove(Keys.emergencySubject)
                prefs.remove(Keys.emergencyStartedElapsed)
                prefs.remove(Keys.emergencyBootCount)
            }
        }
    }
