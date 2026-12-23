package com.dculus.vesper.core.data.repository

import com.dculus.vesper.core.model.AppSettings
import com.dculus.vesper.core.model.Block
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.BreakSession
import com.dculus.vesper.core.model.EmergencyRequest
import com.dculus.vesper.core.model.FocusSession
import com.dculus.vesper.core.model.LinkedDevice
import com.dculus.vesper.core.model.LockedApp
import com.dculus.vesper.core.model.Strictness
import kotlinx.coroutines.flow.Flow
import java.time.Instant

interface BlockRepository {
    /** Blocks of [target], oldest first (by `createdAt`). */
    fun observeByTarget(target: BlockTarget): Flow<List<Block>>

    fun observe(id: String): Flow<Block?>

    suspend fun get(id: String): Block?

    /** Inserts or replaces the block, including its app set. */
    suspend fun upsert(block: Block)

    /** No-op when [id] does not exist. */
    suspend fun setEnabled(
        id: String,
        enabled: Boolean,
    )

    suspend fun delete(id: String)
}

interface LockedAppsRepository {
    /** Locked apps of every target, oldest first (by `since`). */
    fun observeAll(): Flow<List<LockedApp>>

    fun observeByTarget(target: BlockTarget): Flow<List<LockedApp>>

    /** Locks [pkg] for [target] as of now; locking an already locked app keeps the original `since`. */
    suspend fun lock(
        pkg: String,
        target: BlockTarget,
    )

    suspend fun unlock(
        pkg: String,
        target: BlockTarget,
    )
}

interface BreakRepository {
    /**
     * The stored break, or null. An elapsed break stays stored until [end] is called;
     * callers compare `endsAt` with the clock.
     */
    fun observe(): Flow<BreakSession?>

    /** The strictness chosen for the last break that was started; off until then. */
    val lastStrictness: Flow<Strictness>

    /**
     * Starts a break of [mins] minutes from now, replacing any current one, and remembers [strictness] as the last
     * choice. [mins] must be positive.
     */
    suspend fun start(
        mins: Int,
        strictness: Strictness = Strictness.OFF,
    )

    suspend fun end()
}

/** The one emergency unlock that can be under way; see `emergencyState`. */
interface EmergencyUnlockRepository {
    fun observe(): Flow<EmergencyRequest?>

    /** Replaces any other request. */
    suspend fun start(request: EmergencyRequest)

    suspend fun clear()
}

interface SettingsRepository {
    val settings: Flow<AppSettings>

    /** Daily screen-time goal in minutes; 180 (3 h) until set. */
    val screenTimeGoalMins: Flow<Int>

    /** Apps of this phone that stay open during breaks, focus sessions and "lock all"; empty until chosen. */
    val alwaysAllowedApps: Flow<Set<String>>

    suspend fun setOnboardingComplete(complete: Boolean)

    suspend fun setAccountSkipped(skipped: Boolean)

    suspend fun setFocusSession(session: FocusSession?)

    suspend fun setAllLocked(locked: Boolean)

    suspend fun setAccessibilityConsentAt(at: Instant?)

    suspend fun setUsageWarningGlow(enabled: Boolean)

    suspend fun setAppStartTimer(enabled: Boolean)

    /** [mins] must be positive. */
    suspend fun setScreenTimeGoalMins(mins: Int)

    /** Adds [pkg] to [alwaysAllowedApps] or removes it. */
    suspend fun setAppAlwaysAllowed(
        pkg: String,
        allowed: Boolean,
    )
}

interface LinkedDevicesRepository {
    /** Child phones linked to this one, oldest link first. From `:core:sync`; empty without an account or Firebase. */
    fun observeAll(): Flow<List<LinkedDevice>>
}

interface AccountProfileRepository {
    /** First name of the signed-in account, or null without an account (or without a name). */
    fun observeFirstName(): Flow<String?>
}
