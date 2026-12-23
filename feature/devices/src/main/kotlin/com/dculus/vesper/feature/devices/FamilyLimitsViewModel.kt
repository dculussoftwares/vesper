package com.dculus.vesper.feature.devices

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dculus.vesper.core.data.repository.LinkedDevicesRepository
import com.dculus.vesper.core.model.Bedtime
import com.dculus.vesper.core.model.FAMILY_VERSION
import com.dculus.vesper.core.model.FamilyLimits
import com.dculus.vesper.core.model.LinkedDevice
import com.dculus.vesper.core.model.localDate
import com.dculus.vesper.core.sync.AuthRepository
import com.dculus.vesper.core.sync.BonusEvent
import com.dculus.vesper.core.sync.CommandSender
import com.dculus.vesper.core.sync.CommandStatus
import com.dculus.vesper.core.sync.Delivery
import com.dculus.vesper.core.sync.DeliveryState
import com.dculus.vesper.core.sync.DeviceApp
import com.dculus.vesper.core.sync.DeviceTarget
import com.dculus.vesper.core.sync.FamilyLimitsRepository
import com.dculus.vesper.core.sync.RemoteCommand
import com.dculus.vesper.core.sync.RemoteDeviceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.time.Clock
import java.time.Instant
import javax.inject.Inject

/** What the "Daily limit and bedtime" section of one phone shows. */
internal data class FamilyUiState(
    val deviceName: String,
    /** False: the phone's Vesper Kids is too old to enforce any of this. */
    val supported: Boolean = true,
    val offline: Boolean = false,
    /** Null until read. */
    val limits: FamilyLimits? = null,
    /** Today's screen time on the phone; null until it has reported any. */
    val todayMins: Int? = null,
    /** Extra minutes given for today's daily limit. */
    val bonusTodayMins: Int = 0,
    /** The phone's apps, for extra time on one of them. */
    val apps: List<DeviceApp> = emptyList(),
) {
    val usedUp: Boolean
        get() {
            val daily = limits?.dailyMins ?: return false
            return todayMins != null && todayMins >= daily + bonusTodayMins
        }

    val leftMins: Int?
        get() {
            val daily = limits?.dailyMins ?: return null
            return todayMins?.let { (daily + bonusTodayMins - it).coerceAtLeast(0) }
        }
}

/** A one-off message; the route turns it into a toast. */
internal sealed interface FamilyEvent {
    data class DailySaved(
        val device: String,
        val on: Boolean,
    ) : FamilyEvent

    data class BedtimeSaved(
        val device: String,
        val on: Boolean,
    ) : FamilyEvent

    /** [app] is null for the daily limit. */
    data class Gave(
        val device: String,
        val mins: Int,
        val app: String?,
    ) : FamilyEvent

    /** Stored; it applies when the phone is back. */
    data class Offline(
        val device: String,
    ) : FamilyEvent

    /** Extra time for today is queued for a phone that is not answering. */
    data class BonusOffline(
        val device: String,
    ) : FamilyEvent

    data class Failed(
        val device: String,
    ) : FamilyEvent
}

private const val STOP_TIMEOUT_MS = 5_000L
private const val DATE_TICK_MS = 60_000L

/**
 * Daily limit, bedtime and bonus time of one child phone. Limits are a direct write of the device's settings document;
 * bonus time is a command, so it is given once and only once.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class FamilyLimitsViewModel
    @Inject
    constructor(
        savedState: SavedStateHandle,
        private val devices: LinkedDevicesRepository,
        private val limits: FamilyLimitsRepository,
        private val remote: RemoteDeviceRepository,
        private val sender: CommandSender,
        private val auth: AuthRepository,
        private val clock: Clock,
    ) : ViewModel() {
        private val deviceId: String = savedState.get<String>("deviceId").orEmpty()
        private val events = Channel<FamilyEvent>(Channel.BUFFERED)

        internal val messages: Flow<FamilyEvent> = events.receiveAsFlow()

        /** Null while there is no such phone to show. */
        internal val state: StateFlow<FamilyUiState?> =
            auth.currentUser
                .map { it?.uid }
                .distinctUntilChanged()
                .flatMapLatest { uid ->
                    if (uid == null) flowOf(null) else stateOf(DeviceTarget(uid, deviceId))
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

        private fun ticks(): Flow<Instant> =
            flow {
                while (true) {
                    emit(clock.instant())
                    delay(DATE_TICK_MS)
                }
            }

        private fun stateOf(target: DeviceTarget): Flow<FamilyUiState?> {
            val device = devices.observeAll().map { list -> list.firstOrNull { it.id == deviceId } }
            val current = limits.observeLimits(target).map<FamilyLimits, FamilyLimits?> { it }
            return combine(
                device,
                current.keepingLastOnError(null, "limits"),
                limits.observeBonuses(target).keepingLastOnError(emptyList(), "bonus time"),
                remote.observeApps(target).keepingLastOnError(emptyList(), "apps"),
                ticks(),
            ) { d, l, bonuses, apps, _ ->
                d?.let {
                    FamilyUiState(
                        deviceName = it.name,
                        supported = (it.familyVersion ?: 0) >= FAMILY_VERSION,
                        offline = !it.online,
                        limits = l,
                        todayMins = it.todayMins,
                        bonusTodayMins = bonusToday(it, bonuses),
                        apps = apps.sortedBy { app -> app.label.lowercase() },
                    )
                }
            }
        }

        /** Extra time on the daily limit given on the phone's own today, unless it never arrived. */
        private fun bonusToday(
            device: LinkedDevice,
            bonuses: List<BonusEvent>,
        ): Int {
            val now = clock.instant()
            val today = device.localDate(now, clock.zone)
            return bonuses
                .filter { it.pkg == null }
                .filter { it.status == CommandStatus.DONE || it.status == CommandStatus.PENDING }
                .filter { device.localDate(it.createdAt ?: now, clock.zone) == today }
                .sumOf { it.mins }
        }

        fun setDailyLimit(mins: Int?) =
            save({ FamilyEvent.DailySaved(it, mins != null) }) { limits.setDailyLimit(it, mins) }

        fun setBedtime(bedtime: Bedtime?) =
            save({ FamilyEvent.BedtimeSaved(it, bedtime != null) }) { limits.setBedtime(it, bedtime) }

        /** Writes, then says how it went: a phone that is offline gets it later. */
        @Suppress("TooGenericExceptionCaught")
        private fun save(
            saved: (String) -> FamilyEvent,
            write: suspend (DeviceTarget) -> Unit,
        ) {
            val shown = state.value ?: return
            viewModelScope.launch {
                val target = target() ?: return@launch
                try {
                    // No answer means this phone is offline: the write stays queued.
                    val sent = withTimeoutOrNull(Delivery.OFFLINE_AFTER_MILLIS) { write(target) } != null
                    val later = !sent || shown.offline
                    events.trySend(if (later) FamilyEvent.Offline(shown.deviceName) else saved(shown.deviceName))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.w(e, "Saving the limits was refused")
                    events.trySend(FamilyEvent.Failed(shown.deviceName))
                }
            }
        }

        /** [mins] more on today's daily limit, or on [app]. */
        fun giveTime(
            mins: Int,
            app: DeviceApp?,
        ) {
            val name = state.value?.deviceName ?: return
            viewModelScope.launch {
                val target = target() ?: return@launch
                events.trySend(FamilyEvent.Gave(name, mins, app?.label))
                sender.send(target, RemoteCommand.BonusTime(mins, app?.pkg)).collect { delivery ->
                    when (delivery) {
                        DeliveryState.OFFLINE -> events.trySend(FamilyEvent.BonusOffline(name))
                        DeliveryState.FAILED, DeliveryState.EXPIRED -> events.trySend(FamilyEvent.Failed(name))
                        DeliveryState.PENDING, DeliveryState.DONE -> Unit
                    }
                }
            }
        }

        private suspend fun target(): DeviceTarget? = auth.currentUser.first()?.let { DeviceTarget(it.uid, deviceId) }
    }
