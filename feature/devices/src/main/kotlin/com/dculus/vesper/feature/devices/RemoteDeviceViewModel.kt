package com.dculus.vesper.feature.devices

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dculus.vesper.core.analytics.Analytics
import com.dculus.vesper.core.analytics.AnalyticsBuckets
import com.dculus.vesper.core.analytics.AnalyticsEvents
import com.dculus.vesper.core.analytics.NoAnalytics
import com.dculus.vesper.core.data.repository.LinkedDevicesRepository
import com.dculus.vesper.core.model.LinkedDevice
import com.dculus.vesper.core.model.TamperAlert
import com.dculus.vesper.core.model.TamperKind
import com.dculus.vesper.core.model.UnlockRequest
import com.dculus.vesper.core.model.fallbackAppLabel
import com.dculus.vesper.core.model.hasDerivedOfflineAlert
import com.dculus.vesper.core.model.localDate
import com.dculus.vesper.core.sync.AnsweredRequestNotifications
import com.dculus.vesper.core.sync.AuthRepository
import com.dculus.vesper.core.sync.CommandSender
import com.dculus.vesper.core.sync.DeliveryState
import com.dculus.vesper.core.sync.DeviceApp
import com.dculus.vesper.core.sync.DeviceTarget
import com.dculus.vesper.core.sync.DeviceUnlinkRepository
import com.dculus.vesper.core.sync.MAX_DEVICE_NAME
import com.dculus.vesper.core.sync.NoRequestNotifications
import com.dculus.vesper.core.sync.RemoteBlock
import com.dculus.vesper.core.sync.RemoteCommand
import com.dculus.vesper.core.sync.RemoteDeviceRepository
import com.dculus.vesper.core.sync.RequestDecisionRepository
import com.dculus.vesper.core.sync.UnlinkResult
import com.dculus.vesper.core.sync.UsageSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/** One app on the child's phone: today's use and whether the parent has it locked. */
internal data class RemoteAppRow(
    val pkg: String,
    val label: String,
    val mins: Int,
    /** 0..1 against the busiest app today; the bar. */
    val fraction: Float,
    val locked: Boolean,
)

/** A tamper alert as the red card shows it: [time] is the local 12-hour `h:mm a` it was raised. */
internal data class RemoteAlertCard(
    val id: String,
    val kind: TamperKind,
    val permission: String?,
    val time: String,
    /** Whole minutes since the alert was raised, 0 for "Just now". */
    val agoMins: Long = 0,
    /** The phone reports when this permission is back, so a dismissed card can be remembered. */
    val tracked: Boolean = false,
)

/** An unlock request as the amber card shows it. */
internal data class RemoteRequestCard(
    val id: String,
    val app: String,
    val minutes: Int,
    /** Whole minutes since the child asked, 0 for "Just now". */
    val agoMins: Long,
)

internal sealed interface RemoteUiState {
    data object Loading : RemoteUiState

    /** The phone is not (or no longer) linked to this account. */
    data object NotFound : RemoteUiState

    data class Ready(
        val device: LinkedDevice,
        val alerts: List<RemoteAlertCard>,
        val requests: List<RemoteRequestCard>,
        val blocks: List<RemoteBlock>,
        val apps: List<RemoteAppRow>,
        /** Minutes of screen time today, or null until the phone has reported any. */
        val todayMins: Int?,
        val unlinking: Boolean = false,
        /** Permission alerts dismissed during this visit and not shown: the header's "Protection off" pill. */
        val tucked: List<RemoteAlertCard> = emptyList(),
        /** Ids of the alerts the parent already sent a reminder for during this visit. */
        val reminded: Set<String> = emptySet(),
    ) : RemoteUiState
}

/** A one-off message for the toast; the route turns it into text. */
internal sealed interface RemoteEvent {
    data class AppLocked(
        val app: String,
        val device: String,
    ) : RemoteEvent

    data class AppUnlocked(
        val app: String,
        val device: String,
    ) : RemoteEvent

    data class FocusStarted(
        val device: String,
    ) : RemoteEvent

    data class FocusStopped(
        val device: String,
    ) : RemoteEvent

    data class AllLocked(
        val device: String,
    ) : RemoteEvent

    data object AllUnlocked : RemoteEvent

    data class Reminded(
        val device: String,
    ) : RemoteEvent

    /** The phone answered that it could not show the reminder. */
    data class RemindFailed(
        val device: String,
    ) : RemoteEvent

    /** The command is stored and will apply when the phone is back. */
    data class Offline(
        val device: String,
    ) : RemoteEvent

    /** A command or write was refused, or expired before the phone answered. */
    data class Failed(
        val device: String,
    ) : RemoteEvent

    /** The parent gave [device] [mins] more minutes. */
    data class RequestApproved(
        val device: String,
        val mins: Int,
    ) : RemoteEvent

    data object RequestDenied : RemoteEvent

    data class Unlinked(
        val device: String,
    ) : RemoteEvent

    data class UnlinkFailed(
        val device: String,
    ) : RemoteEvent

    data class Renamed(
        val device: String,
    ) : RemoteEvent

    data class RenameFailed(
        val device: String,
    ) : RemoteEvent
}

private val TIME_FORMAT = DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.US)
private const val STOP_TIMEOUT_MS = 5_000L
private const val DATE_TICK_MS = 60_000L
private const val RETRY_BASE_MS = 1_000L
private const val RETRY_MAX_MS = 30_000L
private const val MAX_BACKOFF_SHIFT = 5
private const val DEFAULT_PERMISSION = "accessibility"

/** The permission a lost-permission card is about; an alert without one counts as Accessibility. */
internal val RemoteAlertCard.permissionName: String
    get() = permission?.takeIf { it.isNotBlank() } ?: DEFAULT_PERMISSION

/** What only this visit of the screen knows; nothing here is stored. */
private data class VisitState(
    val unlinking: Boolean,
    val dismissedOffline: Instant?,
    val tucked: List<RemoteAlertCard>,
    val restored: Boolean,
    val reminded: Set<String>,
)

/** The id of the offline card that is derived from `lastSeen` and has no document behind it. */
internal const val DERIVED_OFFLINE_ID = "derived-offline"
private const val MINS_PER_HOUR = 60

/**
 * Firestore ends a listener flow on its first error: listen again with backoff. Until the listener has delivered
 * something, [default] stands in; once it has, the last value stays put, so a dropped connection never blanks the
 * screen (an empty usage would show every app at 0m and re-sort the list, then re-sort it back on reconnect).
 */
internal fun <T> Flow<T>.keepingLastOnError(
    default: T,
    what: String,
): Flow<T> =
    flow {
        var delivered = false
        retryWhen { cause, attempt ->
            Timber.w(cause, "Remote device %s listener stopped", what)
            if (!delivered) emit(default)
            delay(minOf(RETRY_BASE_MS shl minOf(attempt.toInt(), MAX_BACKOFF_SHIFT), RETRY_MAX_MS))
            true
        }.collect {
            delivered = true
            emit(it)
        }
    }

/** Whole minutes from [then] to [now], never negative. */
internal fun agoMinutes(
    then: Instant,
    now: Instant,
): Long = Duration.between(then, now).toMinutes().coerceAtLeast(0)

/** Prototype `dlabel`: 15 -> "15m", 60 -> "1h", 90 -> "1h30". */
internal fun minutesLabel(mins: Int): String =
    when {
        mins < MINS_PER_HOUR -> "${mins}m"
        mins % MINS_PER_HOUR == 0 -> "${mins / MINS_PER_HOUR}h"
        else -> "${mins / MINS_PER_HOUR}h${mins % MINS_PER_HOUR}"
    }

/** Today's rows: the phone's apps plus anything it reported using or has locked, busiest first. */
internal fun appRows(
    apps: List<DeviceApp>,
    usage: UsageSummary?,
    locked: Set<String>,
): List<RemoteAppRow> {
    val used = usage?.apps.orEmpty().associateBy { it.pkg }
    val labels = LinkedHashMap<String, String>()
    used.forEach { (pkg, entry) -> labels[pkg] = entry.label }
    apps.forEach { labels[it.pkg] = it.label }
    // A locked package the phone neither listed nor used still gets a row, so the parent can unlock it.
    locked.forEach { labels.getOrPut(it) { fallbackAppLabel(it) } }
    val busiest = used.values.maxOfOrNull { it.mins }?.coerceAtLeast(1) ?: 1
    return labels
        .map { (pkg, label) ->
            val mins = used[pkg]?.mins ?: 0
            RemoteAppRow(pkg, label, mins, (mins.toFloat() / busiest).coerceIn(0f, 1f), pkg in locked)
        }.sortedWith(compareByDescending<RemoteAppRow> { it.mins }.thenBy { it.label.lowercase() })
}

/**
 * The parent's Remote screen for one linked phone: status from the linked-devices list, the apps, usage, blocks and
 * lock state from the device's own documents, and every control as a command ([CommandSender]) or a direct write the
 * rules allow (alert dismissed, block on/off). Unlinking goes through the `unlinkDevice` function.
 */
@Suppress("TooManyFunctions")
@HiltViewModel
class RemoteDeviceViewModel
    @Inject
    constructor(
        savedState: SavedStateHandle,
        devices: LinkedDevicesRepository,
        private val remote: RemoteDeviceRepository,
        private val sender: CommandSender,
        private val unlinker: DeviceUnlinkRepository,
        private val decisions: RequestDecisionRepository,
        private val auth: AuthRepository,
        private val clock: Clock,
        private val analytics: Analytics = NoAnalytics,
        private val requestNotifications: AnsweredRequestNotifications = NoRequestNotifications,
    ) : ViewModel() {
        private val deviceId: String = savedState.get<String>("deviceId").orEmpty()
        private val unlinking = MutableStateFlow(false)

        /** The `lastSeen` of the long-offline stretch the parent dismissed here; a later one shows the card again. */
        private val dismissedOffline = MutableStateFlow<Instant?>(null)
        private val events = Channel<RemoteEvent>(Channel.BUFFERED)

        /**
         * Permission alerts dismissed on this screen. The phone does not report when protection is back, so this is
         * only kept while the screen is open: the header pill brings the card back.
         */
        private val tucked = MutableStateFlow<List<RemoteAlertCard>>(emptyList())
        private val restored = MutableStateFlow(false)
        private val reminded = MutableStateFlow<Set<String>>(emptySet())

        /** Requests being answered, so a double tap sends one decision. */
        private val deciding = ConcurrentHashMap.newKeySet<String>()

        /** Toast messages, each delivered once. */
        internal val messages: Flow<RemoteEvent> = events.receiveAsFlow()

        internal val state: StateFlow<RemoteUiState> =
            auth.currentUser
                .map { it?.uid }
                .distinctUntilChanged()
                .flatMapLatest { uid ->
                    if (uid == null) flowOf(RemoteUiState.NotFound) else readyFlow(devices, DeviceTarget(uid, deviceId))
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), RemoteUiState.Loading)

        /** The clock, re-read each minute so the child's day rolls over without waiting for a new snapshot. */
        private fun ticks(): Flow<Instant> =
            flow {
                while (true) {
                    emit(clock.instant())
                    delay(DATE_TICK_MS)
                }
            }

        private fun readyFlow(
            devices: LinkedDevicesRepository,
            target: DeviceTarget,
        ): Flow<RemoteUiState> {
            val device =
                devices
                    .observeAll()
                    .map { list ->
                        list.firstOrNull { it.id == deviceId }
                    }.distinctUntilChanged()
            val apps = remote.observeApps(target).keepingLastOnError(emptyList(), "apps")
            // Usage counts only when it is for the child's own today (its reported offset, else this phone's zone).
            val usage =
                combine(
                    ticks(),
                    device,
                    remote.observeLatestUsage(target).keepingLastOnError(null, "usage"),
                ) { now, d, latest ->
                    latest?.takeIf { it.date == d.localDate(now, clock.zone).toString() }
                }
            val blocks = remote.observeBlocks(target).keepingLastOnError(emptyList(), "blocks")
            val locked = remote.observeLocked(target).keepingLastOnError(emptySet(), "locks")
            val details = combine(apps, usage, locked) { a, u, l -> Triple(appRows(a, u, l), u?.totalMins, l) }
            val visit =
                combine(unlinking, dismissedOffline, tucked, restored, reminded) { busy, offline, hidden, shown, sent ->
                    VisitState(busy, offline, hidden, shown, sent)
                }
            return combine(
                device,
                details,
                blocks,
                visit,
            ) { d, (rows, total, _), b, v ->
                if (d == null) {
                    RemoteUiState.NotFound
                } else {
                    val now = clock.instant()
                    val open = d.alerts.filter { it.resolved != true }.sortedByDescending { it.createdAt }
                    val live = open.filter { !it.dismissed }.map { it.toCard() }
                    // Dismissed but still off: stored for phones that report it, else only remembered for this visit.
                    val stored =
                        open
                            .filter { it.dismissed && it.kind == TamperKind.PERMISSION_LOST && it.resolved == false }
                            .map { it.toCard() }
                    val hidden =
                        (stored + v.tucked.filterNot { it.tracked })
                            .distinctBy { it.id }
                            .filter { card -> live.none { it.id == card.id } }
                    RemoteUiState.Ready(
                        device = d,
                        alerts =
                            live
                                .plus(if (v.restored) hidden else emptyList())
                                .plus(derivedOfflineCard(d, v.dismissedOffline)),
                        tucked = if (v.restored) emptyList() else hidden,
                        reminded = v.reminded,
                        requests = d.requests.map { it.toCard(now) },
                        blocks = b,
                        apps = rows,
                        todayMins = total ?: d.todayMins,
                        unlinking = v.unlinking,
                    )
                }
            }
        }

        /** The "Offline for a while" card, derived from `lastSeen`: no function writes it, so Dismiss is local. */
        private fun derivedOfflineCard(
            device: LinkedDevice,
            dismissed: Instant?,
        ): List<RemoteAlertCard> {
            val seen = device.lastSeen
            return if (device.hasDerivedOfflineAlert && seen != null && seen != dismissed) {
                listOf(
                    RemoteAlertCard(
                        DERIVED_OFFLINE_ID,
                        TamperKind.OFFLINE,
                        null,
                        TIME_FORMAT.format(seen.atZone(clock.zone)),
                        agoMinutes(seen, clock.instant()),
                    ),
                )
            } else {
                emptyList()
            }
        }

        private fun TamperAlert.toCard() =
            RemoteAlertCard(
                id,
                kind,
                permission,
                TIME_FORMAT.format(createdAt.atZone(clock.zone)),
                agoMinutes(createdAt, clock.instant()),
                tracked = resolved != null,
            )

        private fun UnlockRequest.toCard(now: Instant) = RemoteRequestCard(id, app, minutes, agoMinutes(createdAt, now))

        private val ready: RemoteUiState.Ready? get() = state.value as? RemoteUiState.Ready

        private fun deviceName() = ready?.device?.name.orEmpty()

        private suspend fun target(): DeviceTarget? = auth.currentUser.first()?.let { DeviceTarget(it.uid, deviceId) }

        /** Sends [command]; [then] runs once it is queued. A later offline or failed delivery is reported too. */
        private fun send(
            command: RemoteCommand,
            then: () -> Unit = {},
        ) {
            val name = deviceName()
            viewModelScope.launch {
                val target = target() ?: return@launch
                then()
                sender.send(target, command).collect { delivery ->
                    when (delivery) {
                        DeliveryState.OFFLINE -> events.trySend(RemoteEvent.Offline(name))
                        DeliveryState.FAILED, DeliveryState.EXPIRED -> events.trySend(RemoteEvent.Failed(name))
                        DeliveryState.PENDING, DeliveryState.DONE -> Unit
                    }
                }
            }
        }

        fun setLocked(
            app: String,
            pkg: String,
            locked: Boolean,
        ) {
            val name = deviceName()
            analytics.track(
                AnalyticsEvents.QUICK_LOCK,
                mapOf(
                    AnalyticsEvents.Props.ENABLED to locked,
                    AnalyticsEvents.Props.PACKAGE to pkg,
                    AnalyticsEvents.Props.TARGET to "child",
                ),
            )
            send(if (locked) RemoteCommand.BlockApp(pkg) else RemoteCommand.UnblockApp(pkg)) {
                events.trySend(if (locked) RemoteEvent.AppLocked(app, name) else RemoteEvent.AppUnlocked(app, name))
            }
        }

        fun startFocus(mins: Int) {
            val name = deviceName()
            analytics.track(
                AnalyticsEvents.FOCUS_STARTED,
                mapOf(AnalyticsEvents.Props.MINUTES to AnalyticsBuckets.nearest5(mins.toLong())),
            )
            send(RemoteCommand.StartFocus(mins)) { events.trySend(RemoteEvent.FocusStarted(name)) }
        }

        fun stopFocus() {
            val name = deviceName()
            send(RemoteCommand.StopFocus) { events.trySend(RemoteEvent.FocusStopped(name)) }
        }

        /** Locks every app on the phone except the always-allowed ones, with no end. Delivery as for any command. */
        fun lockAll() {
            val name = deviceName()
            analytics.track(AnalyticsEvents.REMOTE_LOCK, mapOf(AnalyticsEvents.Props.ENABLED to true))
            send(RemoteCommand.LockAll) { events.trySend(RemoteEvent.AllLocked(name)) }
        }

        fun unlockAll() {
            analytics.track(AnalyticsEvents.REMOTE_LOCK, mapOf(AnalyticsEvents.Props.ENABLED to false))
            send(RemoteCommand.UnlockAll) { events.trySend(RemoteEvent.AllUnlocked) }
        }

        /** One reminder per lost permission; the card's button stays "Reminder sent" unless none could be delivered. */
        internal fun remind(alerts: List<RemoteAlertCard>) {
            val fresh = alerts.filter { it.id !in reminded.value }
            if (fresh.isEmpty()) return
            val ids = fresh.map { it.id }.toSet()
            reminded.update { it + ids }
            analytics.track(AnalyticsEvents.REMINDER_SENT)
            val name = deviceName()
            viewModelScope.launch {
                val target = target()
                if (target == null) {
                    reminded.update { it - ids }
                    return@launch
                }
                // Several permissions are several commands, but the parent hears about it once.
                val permissions = fresh.map { it.permissionName }.distinct()
                var delivered = 0
                var offlineTold = false
                var failedTold = false
                permissions
                    .map { sender.send(target, RemoteCommand.RemindPermission(it)) }
                    .merge()
                    .collect { delivery ->
                        when (delivery) {
                            DeliveryState.DONE -> {
                                if (++delivered == permissions.size) events.trySend(RemoteEvent.Reminded(name))
                            }

                            DeliveryState.OFFLINE -> {
                                if (!offlineTold) events.trySend(RemoteEvent.Offline(name))
                                offlineTold = true
                            }

                            DeliveryState.FAILED, DeliveryState.EXPIRED -> {
                                reminded.update { it - ids }
                                if (!failedTold) events.trySend(RemoteEvent.RemindFailed(name))
                                failedTold = true
                            }

                            DeliveryState.PENDING -> {
                                Unit
                            }
                        }
                    }
            }
        }

        /**
         * Answers an unlock request: [mins] more minutes, or 0 for No. The toast shows at once (as in the prototype);
         * the decision and the command for the phone go out in one write, which Firestore keeps while offline.
         */
        @Suppress("TooGenericExceptionCaught")
        internal fun decide(
            request: RemoteRequestCard,
            mins: Int,
        ) {
            if (!deciding.add(request.id)) return
            val name = deviceName()
            viewModelScope.launch {
                val target = target()
                if (target == null) {
                    deciding.remove(request.id)
                    return@launch
                }
                events.trySend(
                    if (mins > 0) {
                        RemoteEvent.RequestApproved(name, mins)
                    } else {
                        RemoteEvent.RequestDenied
                    },
                )
                try {
                    // The push for it has nothing left to ask.
                    requestNotifications.cancel(request.id)
                    decisions.decide(target, request.id, mins)
                    analytics.track(
                        AnalyticsEvents.REQUEST_ANSWERED,
                        mapOf(
                            AnalyticsEvents.Props.DECISION to
                                if (mins >
                                    0
                                ) {
                                    "granted"
                                } else {
                                    "declined"
                                },
                            AnalyticsEvents.Props.MINUTES to AnalyticsBuckets.nearest5(mins.toLong()),
                        ),
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.w(e, "Answering the request was refused")
                    events.trySend(RemoteEvent.Failed(name))
                    // Only a failure frees the request for another try; after a success the card goes away.
                    deciding.remove(request.id)
                }
            }
        }

        internal fun dismiss(alert: RemoteAlertCard) {
            if (alert.id == DERIVED_OFFLINE_ID) {
                dismissedOffline.value = ready?.device?.lastSeen
            } else {
                write { remote.dismissAlert(it, alert.id) }
            }
        }

        /** Dismisses the whole "Protection off" card and keeps the header pill as the way back to it. */
        internal fun dismissProtection(alerts: List<RemoteAlertCard>) {
            val ids = alerts.map { it.id }.toSet()
            tucked.update { old -> old.filter { it.id !in ids } + alerts }
            restored.value = false
            // A card brought back from the pill was already written as dismissed.
            val stored =
                ready
                    ?.device
                    ?.alerts
                    .orEmpty()
                    .filter { !it.dismissed }
                    .map { it.id }
                    .toSet()
            alerts.filter { it.id in stored }.forEach(::dismiss)
        }

        fun showProtection() {
            restored.value = true
        }

        fun setBlockEnabled(
            blockId: String,
            enabled: Boolean,
        ) {
            write {
                remote.setBlockEnabled(it, blockId, enabled)
                analytics.track(
                    AnalyticsEvents.BLOCK_TOGGLED,
                    mapOf(
                        AnalyticsEvents.Props.ENABLED to enabled,
                        AnalyticsEvents.Props.TARGET to "child",
                    ),
                )
            }
        }

        @Suppress("TooGenericExceptionCaught")
        private fun write(action: suspend (DeviceTarget) -> Unit) {
            val name = deviceName()
            viewModelScope.launch {
                val target = target() ?: return@launch
                try {
                    action(target)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.w(e, "Remote device write was refused")
                    events.trySend(RemoteEvent.Failed(name))
                }
            }
        }

        /** Gives the phone a new name; a blank or unchanged name does nothing. */
        @Suppress("TooGenericExceptionCaught")
        fun rename(newName: String) {
            val trimmed = newName.trim().take(MAX_DEVICE_NAME)
            val old = deviceName()
            if (trimmed.isEmpty() || trimmed == old) return
            viewModelScope.launch {
                val target = target() ?: return@launch
                try {
                    remote.renameDevice(target, trimmed)
                    events.trySend(RemoteEvent.Renamed(trimmed))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.w(e, "Renaming the phone was refused")
                    events.trySend(RemoteEvent.RenameFailed(old))
                }
            }
        }

        fun unlink() {
            if (unlinking.value) return
            val name = deviceName()
            unlinking.value = true
            viewModelScope.launch {
                val result = unlinker.unlink(deviceId)
                unlinking.value = false
                if (result == UnlinkResult.Unlinked) analytics.track(AnalyticsEvents.PHONE_UNLINKED)
                events.trySend(
                    if (result == UnlinkResult.Unlinked) RemoteEvent.Unlinked(name) else RemoteEvent.UnlinkFailed(name),
                )
            }
        }
    }
