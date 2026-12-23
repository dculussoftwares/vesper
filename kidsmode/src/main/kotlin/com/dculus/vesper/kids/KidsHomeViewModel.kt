package com.dculus.vesper.kids

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dculus.vesper.core.blocking.engine.FamilyRulesSource
import com.dculus.vesper.core.blocking.permissions.PermissionsRepository
import com.dculus.vesper.core.data.repository.LockedAppsRepository
import com.dculus.vesper.core.data.repository.SettingsRepository
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.FamilyRules
import com.dculus.vesper.core.sync.DeviceTarget
import com.dculus.vesper.core.sync.DeviceUnlinkRepository
import com.dculus.vesper.core.sync.KidsHomeRepository
import com.dculus.vesper.core.sync.KidsRule
import com.dculus.vesper.core.sync.UnlinkResult
import com.dculus.vesper.core.usage.UsageStatsDataSource
import com.dculus.vesper.kids.monitoring.LinkReset
import com.dculus.vesper.kids.monitoring.LinkWatcher
import com.dculus.vesper.kids.monitoring.ParentLinkStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import java.time.Clock
import java.time.Duration
import java.time.ZoneId
import javax.inject.Inject

/** Why "Unlink" did not go through. */
enum class UnlinkError { Network, Other }

/** How the Home screen ended. */
enum class HomeOutcome {
    /** The child unlinked: the screen shows "Unlinked. {parent} has been notified." and goes back to Link. */
    Unlinked,

    /** The parent unlinked this phone or deleted their account, or the link is missing: back to Link, quietly. */
    Reset,
}

/**
 * [todayMins] is null until the first reading. [parentName] is null only when this phone is no longer linked.
 * [rulesLoading] holds until the parent's rules have been read once. [blockingOff]: no engine can block on this phone
 * (no Accessibility, and not both Usage access and Display over other apps), so the parent's rules do nothing.
 */
data class KidsHomeUiState(
    val parentName: String? = null,
    val todayMins: Int? = null,
    val rules: List<KidsRule> = emptyList(),
    val rulesLoading: Boolean = false,
    val blockingOff: Boolean = false,
    /** The parent has locked every app, started a focus session or locked single apps: not a rule, but it blocks. */
    val lockedByParent: Boolean = false,
    /** Accessibility is switched on but its service died: the child must turn it off and on again. */
    val accessibilityStuck: Boolean = false,
    /** Battery use is "Restricted": Android stops this app in the background. */
    val backgroundRestricted: Boolean = false,
    /** Daily limit, bedtime and bonus time from the parent; only today's and still running bonuses. */
    val family: FamilyRules = FamilyRules(),
    val confirming: Boolean = false,
    val working: Boolean = false,
    val error: UnlinkError? = null,
    val outcome: HomeOutcome? = null,
)

/**
 * Kids: Home. Shows who manages this phone, today's total and the rules the parent set (read-only), and lets the child
 * unlink through `unlinkDevice`. Whenever the device document is gone (the parent unlinked, or deleted their
 * account), the link is cleared here and the screen goes back to Link.
 */
@HiltViewModel
class KidsHomeViewModel
    @Inject
    constructor(
        private val linkStore: ParentLinkStore,
        private val home: KidsHomeRepository,
        private val watcher: LinkWatcher,
        private val unlinkRepository: DeviceUnlinkRepository,
        private val usage: UsageStatsDataSource,
        private val linkReset: LinkReset,
        private val clock: Clock,
        private val permissions: PermissionsRepository,
        private val settings: SettingsRepository,
        private val lockedApps: LockedAppsRepository,
        private val familyRules: FamilyRulesSource,
    ) : ViewModel() {
        internal companion object {
            const val TODAY_REFRESH_MILLIS = 60_000L
            const val RETRY_MILLIS = 30_000L
        }

        private val _state = MutableStateFlow(KidsHomeUiState(parentName = linkStore.parentName, rulesLoading = true))
        val state: StateFlow<KidsHomeUiState> = _state.asStateFlow()

        private var finished = false

        private var target: DeviceTarget? = null

        init {
            val target = linkStore.parentUid?.let { parent -> linkStore.deviceId?.let { DeviceTarget(parent, it) } }
            this.target = target
            if (target == null || linkStore.parentName == null) {
                // Not linked (anymore): nothing to show here.
                finish(HomeOutcome.Reset)
            } else {
                viewModelScope.launch {
                    watcher.untilGone(target)
                    // Gone while the child's own unlink is on its way counts as that unlink; no need to wait for it.
                    finish(if (_state.value.working) HomeOutcome.Unlinked else HomeOutcome.Reset)
                }
                viewModelScope.launch { retrying("rules") { watchRules(target) } }
                viewModelScope.launch { refreshToday() }
                viewModelScope.launch { watchFamily() }
                viewModelScope.launch {
                    combine(settings.settings, lockedApps.observeByTarget(BlockTarget.ThisPhone)) { s, locked ->
                        (s.allLocked || locked.isNotEmpty()) to s.focusSession?.endsAt
                    }.transformLatest { (always, endsAt) ->
                        val remaining = endsAt?.let { Duration.between(clock.instant(), it).toMillis() } ?: 0L
                        emit(always || remaining > 0)
                        if (!always && remaining > 0) {
                            // The focus session ends by itself: look again then.
                            delay(remaining)
                            emit(false)
                        }
                    }.collect { locked -> _state.update { it.copy(lockedByParent = locked) } }
                }
                // Read again each time the child comes back, for instance from the settings screen.
                viewModelScope.launch {
                    permissions.observe().collect { p ->
                        _state.update {
                            it.copy(
                                blockingOff = !p.canBlockInEitherMode,
                                accessibilityStuck = p.accessibilityStuck,
                                backgroundRestricted = p.backgroundRestricted,
                            )
                        }
                    }
                }
            }
        }

        private suspend fun watchRules(target: DeviceTarget) {
            home.observeRules(target).collect { rules ->
                _state.update { it.copy(rules = rules, rulesLoading = false) }
            }
        }

        /** The phone's own copy, so it shows offline too; re-read each minute for midnight and bonuses ending. */
        private suspend fun watchFamily() {
            val ticks =
                flow {
                    while (true) {
                        emit(clock.instant())
                        delay(TODAY_REFRESH_MILLIS)
                    }
                }
            combine(familyRules.observe(), ticks) { rules, now ->
                val today = now.atZone(clock.zone).toLocalDate()
                rules.copy(
                    bonuses = rules.bonuses.filter { it.date == today },
                    appBonuses = rules.appBonuses.filter { it.until > now },
                )
            }.collect { family -> _state.update { it.copy(family = family) } }
        }

        /** Runs [block] again after a pause whenever it fails (a lost connection); it ends when [block] returns. */
        @Suppress("TooGenericExceptionCaught")
        private suspend fun retrying(
            what: String,
            block: suspend () -> Unit,
        ) {
            while (!finished) {
                try {
                    block()
                    return
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.w(e, "Watching %s failed; will retry", what)
                    delay(RETRY_MILLIS)
                }
            }
        }

        @Suppress("TooGenericExceptionCaught")
        private suspend fun refreshToday() {
            while (!finished) {
                try {
                    val today = clock.instant().atZone(ZoneId.systemDefault()).toLocalDate()
                    val mins = usage.dayUsage(today).totalMins
                    _state.update { it.copy(todayMins = mins) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.w(e, "Reading today's screen time failed")
                }
                delay(TODAY_REFRESH_MILLIS)
            }
        }

        /** The permission state right now, for the head of a shared blocking log. */
        fun permissionsLine(): String {
            val p = permissions.current()
            return "usage=${p.usage} overlay=${p.overlay} accessibility=${p.accessibility} " +
                "notifications=${p.notifications} battery-unrestricted=${p.batteryUnrestricted} " +
                "accessibility-running=${p.accessibilityRunning} background-restricted=${p.backgroundRestricted} " +
                "blocking-off=${_state.value.blockingOff}"
        }

        /** "Unlink from {parent}": asks first. */
        fun askToUnlink() {
            if (_state.value.working) return
            _state.update { it.copy(confirming = true, error = null) }
        }

        fun dismissConfirm() {
            _state.update { it.copy(confirming = false) }
        }

        /** The child confirmed: the function deletes the device (and tells the parent); then this phone resets. */
        fun confirmUnlink() {
            val current = _state.value
            if (current.working || finished) return
            val parentUid = linkStore.parentUid
            val deviceId = linkStore.deviceId
            if (parentUid == null || deviceId == null) {
                // Another part of the app already ended the link: leave quietly, there is nothing to unlink.
                finish(HomeOutcome.Reset)
                return
            }
            _state.update { it.copy(confirming = false, working = true, error = null) }
            viewModelScope.launch {
                when (val result = unlinkRepository.unlink(deviceId, parentUid)) {
                    UnlinkResult.Unlinked -> {
                        finish(HomeOutcome.Unlinked)
                    }

                    else -> {
                        _state.update {
                            it.copy(
                                working = false,
                                error = if (result == UnlinkResult.Network) UnlinkError.Network else UnlinkError.Other,
                            )
                        }
                    }
                }
            }
        }

        /** Forgets the parent and stops monitoring, once. The name goes first: the service treats it as "linked". */
        private fun finish(outcome: HomeOutcome) {
            if (finished) return
            finished = true
            linkReset.reset(target)
            _state.update { it.copy(working = false, confirming = false, outcome = outcome) }
        }
    }
