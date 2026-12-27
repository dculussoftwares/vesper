package com.dculus.vesper.feature.home

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dculus.vesper.core.analytics.Analytics
import com.dculus.vesper.core.analytics.AnalyticsBuckets
import com.dculus.vesper.core.analytics.AnalyticsEvents
import com.dculus.vesper.core.analytics.NoAnalytics
import com.dculus.vesper.core.blocking.engine.observeBlockingOff
import com.dculus.vesper.core.blocking.permissions.PermissionsRepository
import com.dculus.vesper.core.blocking.strict.StrictChallengeController
import com.dculus.vesper.core.blocking.strict.StrictGate
import com.dculus.vesper.core.data.repository.AccountProfileRepository
import com.dculus.vesper.core.data.repository.BlockRepository
import com.dculus.vesper.core.data.repository.BreakRepository
import com.dculus.vesper.core.data.repository.LinkedDevicesRepository
import com.dculus.vesper.core.data.repository.LockedAppsRepository
import com.dculus.vesper.core.data.repository.SettingsRepository
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.DEFAULT_SCREEN_TIME_GOAL_MINS
import com.dculus.vesper.core.model.Strictness
import com.dculus.vesper.core.model.fallbackAppLabel
import com.dculus.vesper.core.usage.HOURS_PER_DAY
import com.dculus.vesper.core.usage.InstalledAppsRepository
import com.dculus.vesper.core.usage.UsageAccess
import com.dculus.vesper.core.usage.UsageAverages
import com.dculus.vesper.core.usage.UsageRepository
import com.dculus.vesper.core.usage.totalOpens
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import timber.log.Timber
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import javax.inject.Inject

/** One-off results of a Home action. */
internal sealed interface HomeEvent {
    data class BreakStarted(
        val mins: Int,
    ) : HomeEvent

    /** Starting or ending the break could not be stored. */
    data object BreakFailed : HomeEvent

    /** The running break was ended (toast "Break ended"). */
    data object BreakEnded : HomeEvent

    /** A block's switch could not be stored. */
    data object BlockToggleFailed : HomeEvent

    /** The daily screen-time goal was stored (toast "Goal saved"). */
    data object GoalSaved : HomeEvent

    data object GoalFailed : HomeEvent
}

@Suppress("LongParameterList", "TooManyFunctions") // One repository per card on the dashboard.
@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel
    @Inject
    constructor(
        private val breaks: BreakRepository,
        private val clock: Clock,
        private val usage: UsageRepository,
        private val usageAccess: UsageAccess,
        private val blocks: BlockRepository,
        installedApps: InstalledAppsRepository,
        linkedDevices: LinkedDevicesRepository,
        profile: AccountProfileRepository,
        private val settings: SettingsRepository,
        strictGate: StrictGate,
        lockedApps: LockedAppsRepository,
        permissions: PermissionsRepository,
        private val analytics: Analytics = NoAnalytics,
    ) : ViewModel() {
        private val gate = strictGate

        /** Asks before a strict block or break is loosened. */
        val strict: StrictChallengeController = strictGate.controller(viewModelScope)

        /** The strictness picked for the last break. */
        internal val lastBreakStrictness: StateFlow<Strictness> =
            breaks.lastStrictness.stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                Strictness.OFF,
            )

        private val accessGranted = MutableStateFlow(usageAccess.isGranted())

        /** Emits now, then at the start of every minute (the header clock and the current LED column). */
        private val minuteTicks: Flow<Instant> =
            flow {
                while (true) {
                    val now = clock.instant()
                    emit(now)
                    delay(MILLIS_PER_MINUTE - now.toEpochMilli() % MILLIS_PER_MINUTE)
                }
            }

        private fun zoned(now: Instant): ZonedDateTime = ZonedDateTime.ofInstant(now, clock.zone)

        private val header: Flow<HeaderUi> =
            combine(minuteTicks, profile.observeFirstName()) { now, name -> headerFor(zoned(now), name) }

        private class GaugeInputs(
            val averages: UsageAverages,
            val blocked: Int,
            val goalMins: Int,
            val labels: Map<String, String>,
        )

        private val gaugeInputs: Flow<GaugeInputs> =
            combine(
                usage.averages(),
                usage.blockedToday(),
                settings.screenTimeGoalMins,
                installedApps.observeLaunchableApps(),
            ) { averages, blocked, goal, installed ->
                GaugeInputs(averages, blocked, goal, installed.associate { it.pkg to it.label })
            }

        private val gauge: Flow<GaugeUi> =
            accessGranted.flatMapLatest { granted ->
                if (!granted) {
                    flowOf(GaugeUi.NoAccess)
                } else {
                    combine(usage.today(), gaugeInputs, minuteTicks) { today, inputs, now ->
                        GaugeUi.Ready(
                            totalMins = today.totalMins,
                            goalMins = inputs.goalMins,
                            // A started hour always shows at least one lit dot, however short the session.
                            hourlyMins = today.hourlyMillis.map { ceilMins(it) },
                            currentHour = zoned(now).hour,
                            mostUsed =
                                today.apps.maxByOrNull { it.millis }?.let { app ->
                                    MostUsedUi(app.pkg, inputs.labels[app.pkg] ?: fallbackAppLabel(app.pkg), app.mins)
                                },
                            blocked = inputs.blocked,
                            avgMins = inputs.averages.takeIf { it.hasData }?.avgTotalMins,
                            launches = today.totalOpens,
                            unlocks = today.unlocks,
                        )
                    }
                }
            }

        private fun ceilMins(millis: Long): Int = ((millis + MILLIS_PER_MINUTE - 1) / MILLIS_PER_MINUTE).toInt()

        private val blockRows: Flow<List<HomeBlockUi>> =
            combine(
                blocks.observeByTarget(BlockTarget.ThisPhone),
                installedApps.observeLaunchableApps(),
            ) { list, installed ->
                val labels = installed.associate { it.pkg to it.label }
                list.map { b ->
                    HomeBlockUi(
                        block = b,
                        appLabels = b.apps.map { labels[it] ?: fallbackAppLabel(it) },
                        iconApps = (b.apps + b.categoryApps.filter { it in labels }).toList(),
                    )
                }
            }

        /** The dashboard: header, gauge card, this phone's blocks and the linked phones. */
        internal val state: StateFlow<HomeUiState> =
            combine(
                header,
                gauge,
                blockRows,
                linkedDevices.observeAll(),
                observeBlockingOff(permissions, blocks, lockedApps, breaks, clock),
                ::HomeUiState,
            ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), initialState())

        private fun initialState() =
            HomeUiState(
                header = headerFor(zoned(clock.instant()), null),
                gauge = if (accessGranted.value) emptyGauge() else GaugeUi.NoAccess,
                blocks = emptyList(),
                devices = emptyList(),
            )

        private fun emptyGauge() =
            GaugeUi.Ready(
                totalMins = 0,
                goalMins = DEFAULT_SCREEN_TIME_GOAL_MINS,
                hourlyMins = List(HOURS_PER_DAY) { 0 },
                currentHour = zoned(clock.instant()).hour,
                mostUsed = null,
                blocked = 0,
                avgMins = null,
                launches = 0,
                unlocks = 0,
            )

        /** Re-reads the usage-access permission, e.g. when the person returns from the system settings. */
        fun refreshUsageAccess() {
            val granted = usageAccess.isGranted()
            if (!granted) historyPending = true
            accessGranted.value = granted
            if (granted) {
                usage.requestRefresh()
                // Days skipped while access was off fill the average. Retried on later resumes until one scan
                // succeeds; ordinary resumes with nothing pending never rescan the history.
                if (historyPending && !backfilling) viewModelScope.launch { backfillHistory() }
            }
        }

        /** Set while access is off; cleared once a backfill has completed. */
        private var historyPending = !accessGranted.value
        private var backfilling = false

        private suspend fun backfillHistory() {
            backfilling = true
            try {
                usage.backfill()
                // The scan is a no-op when access was revoked meanwhile; keep it pending then.
                if (usageAccess.isGranted()) historyPending = false
            } catch (e: CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                Timber.w(e, "Usage backfill failed")
            } finally {
                backfilling = false
            }
        }

        /** The system "Usage access" settings screen. */
        fun usageSettingsIntent(): Intent = usageAccess.settingsIntent()

        fun setBlockEnabled(
            id: String,
            enabled: Boolean,
        ) {
            viewModelScope.launch {
                runStored(null, HomeEvent.BlockToggleFailed) {
                    strict.guard(
                        check = { blocks.get(id)?.let { gate.forBlock(it, it.copy(enabled = enabled)) } },
                        action = { switchBlock(id, enabled) },
                    )
                }
            }
        }

        private suspend fun switchBlock(
            id: String,
            enabled: Boolean,
        ) = runStored(null, HomeEvent.BlockToggleFailed) {
            blocks.setEnabled(id, enabled)
            analytics.track(
                AnalyticsEvents.BLOCK_TOGGLED,
                mapOf(AnalyticsEvents.Props.ENABLED to enabled, AnalyticsEvents.Props.SCREEN to "home"),
            )
        }

        /** Stores the daily screen-time goal; the gauge follows the stored value. */
        fun setGoal(mins: Int) {
            viewModelScope.launch {
                runStored(HomeEvent.GoalSaved, HomeEvent.GoalFailed) {
                    settings.setScreenTimeGoalMins(mins)
                    analytics.track(
                        AnalyticsEvents.GOAL_CHANGED,
                        mapOf(AnalyticsEvents.Props.MINUTES to AnalyticsBuckets.nearest5(mins.toLong())),
                    )
                }
            }
        }

        /**
         * The break card. The break itself lives in DataStore, so after process death the countdown simply
         * resumes from the stored end time.
         */
        internal val breakUi: StateFlow<BreakUi> =
            breaks
                .observe()
                .flatMapLatest { session ->
                    if (session == null) {
                        flowOf(BreakUi.Idle)
                    } else {
                        val total = Duration.between(session.startedAt, session.endsAt).toMillis()
                        countdown(session.endsAt.toEpochMilli(), total)
                    }
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), BreakUi.Idle)

        private fun countdown(
            endsAtMillis: Long,
            totalMs: Long,
        ): Flow<BreakUi> =
            flow {
                while (true) {
                    val remaining = endsAtMillis - clock.millis()
                    if (remaining <= 0L) {
                        emit(BreakUi.Idle)
                        return@flow
                    }
                    emit(BreakUi.Active(remaining, totalMs))
                    delay(millisToNextTick(remaining))
                }
            }

        private val eventChannel = Channel<HomeEvent>(Channel.BUFFERED)

        /** One-off results for the UI (toasts). */
        internal val events: Flow<HomeEvent> = eventChannel.receiveAsFlow()

        /** Starts a break and reports [HomeEvent.BreakStarted] only once it is stored. */
        fun startBreak(
            mins: Int,
            strictness: Strictness = Strictness.OFF,
        ) {
            viewModelScope.launch {
                runStored(HomeEvent.BreakStarted(mins), HomeEvent.BreakFailed) {
                    breaks.start(mins, strictness)
                    analytics.track(
                        AnalyticsEvents.BREAK_STARTED,
                        mapOf(AnalyticsEvents.Props.MINUTES to AnalyticsBuckets.nearest5(mins.toLong())),
                    )
                }
            }
        }

        fun endBreak() {
            viewModelScope.launch {
                runStored(null, HomeEvent.BreakFailed) {
                    strict.guard(check = gate::forEndingBreak, action = ::stopBreak)
                }
            }
        }

        private suspend fun stopBreak() {
            // Tapped "Tap to end early" (a break that runs out ends by itself and sends nothing).
            analytics.track(AnalyticsEvents.BREAK_ENDED, mapOf(AnalyticsEvents.Props.EARLY to true))
            runStored(HomeEvent.BreakEnded, HomeEvent.BreakFailed) { breaks.end() }
        }

        private suspend fun runStored(
            success: HomeEvent?,
            failure: HomeEvent,
            write: suspend () -> Unit,
        ) {
            try {
                write()
                success?.let { eventChannel.send(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                // A failed storage write must not crash the app; tell the user instead.
                Timber.w(e, "Home update failed")
                eventChannel.send(failure)
            }
        }

        private companion object {
            const val STOP_TIMEOUT_MILLIS = 5_000L
            const val MILLIS_PER_MINUTE = 60_000L
        }
    }
