package com.dculus.vesper.core.testing

import com.dculus.vesper.core.blocking.permissions.PermissionsRepository
import com.dculus.vesper.core.data.repository.AccountProfileRepository
import com.dculus.vesper.core.data.repository.BlockRepository
import com.dculus.vesper.core.data.repository.BreakRepository
import com.dculus.vesper.core.data.repository.CategoryApps
import com.dculus.vesper.core.data.repository.CategoryAppsSource
import com.dculus.vesper.core.data.repository.EmergencyUnlockRepository
import com.dculus.vesper.core.data.repository.LinkedDevicesRepository
import com.dculus.vesper.core.data.repository.LockedAppsRepository
import com.dculus.vesper.core.data.repository.SettingsRepository
import com.dculus.vesper.core.data.repository.withCategoryApps
import com.dculus.vesper.core.model.AppSettings
import com.dculus.vesper.core.model.Block
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.BreakSession
import com.dculus.vesper.core.model.DEFAULT_SCREEN_TIME_GOAL_MINS
import com.dculus.vesper.core.model.EmergencyRequest
import com.dculus.vesper.core.model.FocusSession
import com.dculus.vesper.core.model.LinkedDevice
import com.dculus.vesper.core.model.LockedApp
import com.dculus.vesper.core.model.Permissions
import com.dculus.vesper.core.model.Strictness
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit

/** Permissions a test sets through [state]; everything is granted unless it says otherwise. */
class FakePermissionsRepository(
    initial: Permissions = Permissions(usage = true, accessibility = true, overlay = true, notifications = true),
) : PermissionsRepository {
    val state = MutableStateFlow(initial)

    /** Takes away everything, so nothing can block. */
    fun revokeAll() {
        state.value = Permissions(usage = false, accessibility = false, overlay = false, notifications = false)
    }

    fun grantAll() {
        state.value = Permissions(usage = true, accessibility = true, overlay = true, notifications = true)
    }

    override fun observe(): Flow<Permissions> = state

    override fun current(): Permissions = state.value

    override fun needsRestrictedSettingsGuidance() = false
}

/** The category apps a test sets through [apps]. */
class FakeCategoryApps(
    initial: CategoryApps = CategoryApps(),
) : CategoryAppsSource {
    val apps = MutableStateFlow(initial)

    override fun observe(): Flow<CategoryApps> = apps
}

/** In-memory [BlockRepository]; behaviour is pinned to the Room implementation by a shared contract test. */
class FakeBlockRepository(
    private val categoryApps: CategoryAppsSource = FakeCategoryApps(),
) : BlockRepository {
    private val blocks = MutableStateFlow<Map<String, Block>>(emptyMap())

    override fun observeByTarget(target: BlockTarget): Flow<List<Block>> =
        blocks
            .map { all -> all.values.filter { it.target == target }.sortedBy { it.createdAt } }
            .distinctUntilChanged()
            .withCategoryApps(categoryApps)

    override fun observe(id: String): Flow<Block?> =
        blocks
            .map { listOfNotNull(it[id]) }
            .withCategoryApps(categoryApps)
            .map { it.firstOrNull() }

    override suspend fun get(id: String): Block? = observe(id).first()

    override suspend fun upsert(block: Block) = blocks.update { it + (block.id to block) }

    override suspend fun setEnabled(
        id: String,
        enabled: Boolean,
    ) = blocks.update { all -> all[id]?.let { all + (id to it.copy(enabled = enabled)) } ?: all }

    override suspend fun delete(id: String) = blocks.update { it - id }
}

class FakeLockedAppsRepository(
    private val clock: Clock = TestClock(),
) : LockedAppsRepository {
    private val apps = MutableStateFlow<List<LockedApp>>(emptyList())

    override fun observeAll(): Flow<List<LockedApp>> =
        apps.map { all -> all.sortedBy { it.since } }.distinctUntilChanged()

    override fun observeByTarget(target: BlockTarget): Flow<List<LockedApp>> =
        observeAll().map { all -> all.filter { it.target == target } }.distinctUntilChanged()

    override suspend fun lock(
        pkg: String,
        target: BlockTarget,
    ) = apps.update { all ->
        if (all.any { it.pkg == pkg && it.target == target }) {
            all
        } else {
            all +
                LockedApp(pkg, target, clock.instant().truncatedTo(ChronoUnit.MILLIS))
        }
    }

    override suspend fun unlock(
        pkg: String,
        target: BlockTarget,
    ) = apps.update { all -> all.filterNot { it.pkg == pkg && it.target == target } }
}

class FakeBreakRepository(
    private val clock: Clock = TestClock(),
) : BreakRepository {
    private val session = MutableStateFlow<BreakSession?>(null)

    override fun observe(): Flow<BreakSession?> = session

    private val chosen = MutableStateFlow(Strictness.OFF)

    override val lastStrictness: Flow<Strictness> = chosen

    override suspend fun start(
        mins: Int,
        strictness: Strictness,
    ) {
        require(mins > 0) { "mins must be positive" }
        val now = clock.instant().truncatedTo(ChronoUnit.MILLIS)
        session.value = BreakSession(now, now.plusSeconds(mins * SECONDS_PER_MINUTE), mins, strictness)
        chosen.value = strictness
    }

    override suspend fun end() {
        session.value = null
    }

    private companion object {
        const val SECONDS_PER_MINUTE = 60L
    }
}

class FakeEmergencyUnlockRepository : EmergencyUnlockRepository {
    private val request = MutableStateFlow<EmergencyRequest?>(null)

    override fun observe(): Flow<EmergencyRequest?> = request

    override suspend fun start(request: EmergencyRequest) {
        this.request.value = request
    }

    override suspend fun clear() {
        request.value = null
    }
}

class FakeSettingsRepository(
    initial: AppSettings = AppSettings(),
) : SettingsRepository {
    private val state = MutableStateFlow(initial)

    override val settings: Flow<AppSettings> = state

    private val goalMins = MutableStateFlow(DEFAULT_SCREEN_TIME_GOAL_MINS)

    override val screenTimeGoalMins: Flow<Int> = goalMins

    private val alwaysAllowed = MutableStateFlow(emptySet<String>())

    override val alwaysAllowedApps: Flow<Set<String>> = alwaysAllowed

    override suspend fun setAppAlwaysAllowed(
        pkg: String,
        allowed: Boolean,
    ) = alwaysAllowed.update { if (allowed) it + pkg else it - pkg }

    override suspend fun setOnboardingComplete(complete: Boolean) =
        state.update { it.copy(onboardingComplete = complete) }

    override suspend fun setAccountSkipped(skipped: Boolean) = state.update { it.copy(accountSkipped = skipped) }

    override suspend fun setFocusSession(session: FocusSession?) = state.update { it.copy(focusSession = session) }

    override suspend fun setAllLocked(locked: Boolean) = state.update { it.copy(allLocked = locked) }

    override suspend fun setAccessibilityConsentAt(at: Instant?) = state.update { it.copy(accessibilityConsentAt = at) }

    override suspend fun setUsageWarningGlow(enabled: Boolean) = state.update { it.copy(usageWarningGlow = enabled) }

    override suspend fun setAppStartTimer(enabled: Boolean) = state.update { it.copy(appStartTimer = enabled) }

    override suspend fun setScreenTimeGoalMins(mins: Int) {
        require(mins > 0) { "mins must be positive" }
        goalMins.value = mins
    }
}

class FakeLinkedDevicesRepository(
    initial: List<LinkedDevice> = emptyList(),
) : LinkedDevicesRepository {
    val devices = MutableStateFlow(initial)

    override fun observeAll(): Flow<List<LinkedDevice>> = devices
}

class FakeAccountProfileRepository(
    initialFirstName: String? = null,
) : AccountProfileRepository {
    val firstName = MutableStateFlow(initialFirstName)

    override fun observeFirstName(): Flow<String?> = firstName
}
