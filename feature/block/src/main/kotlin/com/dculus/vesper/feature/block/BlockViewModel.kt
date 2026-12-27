package com.dculus.vesper.feature.block

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dculus.vesper.core.analytics.Analytics
import com.dculus.vesper.core.analytics.AnalyticsEvents
import com.dculus.vesper.core.analytics.NoAnalytics
import com.dculus.vesper.core.blocking.engine.canBlockNow
import com.dculus.vesper.core.blocking.engine.observeBlockingOff
import com.dculus.vesper.core.blocking.permissions.PermissionsRepository
import com.dculus.vesper.core.blocking.strict.StrictChallengeController
import com.dculus.vesper.core.blocking.strict.StrictGate
import com.dculus.vesper.core.data.repository.BlockRepository
import com.dculus.vesper.core.data.repository.BreakRepository
import com.dculus.vesper.core.data.repository.LinkedDevicesRepository
import com.dculus.vesper.core.data.repository.LockedAppsRepository
import com.dculus.vesper.core.data.repository.SettingsRepository
import com.dculus.vesper.core.model.AppInfo
import com.dculus.vesper.core.model.Block
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.LinkedDevice
import com.dculus.vesper.core.model.LockedApp
import com.dculus.vesper.core.model.fallbackAppLabel
import com.dculus.vesper.core.sync.DeliveryState
import com.dculus.vesper.core.sync.ParentDeviceBlocks
import com.dculus.vesper.core.usage.AppUsageStat
import com.dculus.vesper.core.usage.InstalledAppsRepository
import com.dculus.vesper.core.usage.UsageRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.text.Collator
import java.time.Clock
import javax.inject.Inject

enum class BlockTab { BLOCKS, ALL_APPS }

/** One "Blocking on" card: This phone ([device] null) or a linked child phone. */
data class TargetUi(
    val target: BlockTarget,
    val device: LinkedDevice?,
    val activeCount: Int,
)

data class BlockRowUi(
    val block: Block,
    /** Display names of the blocked apps. */
    val appLabels: List<String>,
    /** Today's usage against the allowance of a limit or cycle block; null for the other types. */
    val progress: BlockProgress? = null,
    /** Apps whose icons the card shows. */
    val iconApps: List<String> = block.apps.toList(),
)

/** One row of the All apps tab. [locked] is a manual lock (indefinite) on the selected target. */
data class AppRowUi(
    val pkg: String,
    val label: String,
    val mins: Int,
    val opens: Int,
    val locked: Boolean,
)

data class BlockUiState(
    val targets: List<TargetUi> = listOf(TargetUi(BlockTarget.ThisPhone, null, 0)),
    val selected: BlockTarget = BlockTarget.ThisPhone,
    val tab: BlockTab = BlockTab.BLOCKS,
    val blocks: List<BlockRowUi> = emptyList(),
    /** All apps tab: launchable apps of the selected target, A to Z. */
    val apps: List<AppRowUi> = emptyList(),
    val installedPackages: Set<String> = emptySet(),
    /** True until the blocks and apps have been read once. */
    val loading: Boolean = false,
    /** This phone is selected, has something to enforce and nothing can: show the warning card. */
    val blockingOff: Boolean = false,
) {
    val selectedTarget: TargetUi get() = targets.first { it.target == selected }
}

sealed interface BlockEvent {
    /** Open the block wizard for [target] (a child device id, null = this phone) from [prefill] (a template id). */
    data class OpenWizard(
        val target: String?,
        val prefill: String?,
    ) : BlockEvent

    /** Open the wizard in edit mode, at step 3, for block [blockId] on [target] (null = this phone). */
    data class EditBlock(
        val blockId: String,
        val target: String?,
    ) : BlockEvent

    /** A lock or unlock could not be sent to the child phone [device], or was refused. */
    data class ChildUnreachable(
        val device: String,
    ) : BlockEvent

    /** The child phone [device] has not answered a lock or unlock yet; it applies when it is back. */
    data class ChildOffline(
        val device: String,
    ) : BlockEvent

    /** A block's switch could not be sent to the child phone [device], or was refused. */
    data class ChildSwitchFailed(
        val device: String,
    ) : BlockEvent

    /** A block's switch could not be saved on this phone. */
    data object SwitchFailed : BlockEvent

    /** An app lock on this phone could not be saved. */
    data object LockFailed : BlockEvent
}

/** A lock or unlock sent to a child phone that its report does not show yet. Compared by identity. */
private class SentLock(
    val locked: Boolean,
    /** What the child showed when it was sent. */
    val reported: Boolean,
)

/** A switch sent to a child phone that the server may still refuse. */
private class SentSwitch(
    /** The state to go back to if it is refused. */
    var previous: Boolean,
)

private data class LocalState(
    val selected: BlockTarget = BlockTarget.ThisPhone,
    val tab: BlockTab = BlockTab.BLOCKS,
)

/** What the selected child phone reported: its apps, today's usage and the apps the parent locked on it. */
private data class ChildView(
    /** The child phone this view belongs to; null for none. */
    val deviceId: String? = null,
    val apps: List<AppInfo> = emptyList(),
    val usage: ChildUsage = ChildUsage(),
)

private data class Remote(
    val devices: List<LinkedDevice>,
    val blocksByTarget: Map<BlockTarget, List<Block>>,
    val installed: List<AppInfo>,
    val locked: List<LockedApp>,
    val today: Map<String, AppUsageStat>,
)

@Suppress("TooManyFunctions")
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BlockViewModel
    @Inject
    constructor(
        private val blocks: BlockRepository,
        linkedDevices: LinkedDevicesRepository,
        private val installedApps: InstalledAppsRepository,
        settings: SettingsRepository,
        private val lockedApps: LockedAppsRepository,
        usage: UsageRepository,
        private val deviceBlocks: ParentDeviceBlocks,
        private val child: ChildPhone,
        strictGate: StrictGate,
        private val permissions: PermissionsRepository,
        breaks: BreakRepository,
        clock: Clock,
        private val analytics: Analytics = NoAnalytics,
    ) : ViewModel() {
        private val gate = strictGate

        /** Asks before a strict block of this phone is switched off. */
        val strict: StrictChallengeController = strictGate.controller(viewModelScope)

        private val local = MutableStateFlow(LocalState())
        private val lockMutex = Mutex()

        /** Per child phone and app: the lock last sent. */
        private val sentLocks = mutableMapOf<Pair<String, String>, SentLock>()
        private val switchMutex = Mutex()

        /** Per block of a child phone: the switches sent, oldest first. */
        private val sentSwitches = mutableMapOf<String, MutableList<SentSwitch>>()

        /** Names of the linked child phones by id. */
        private var phones = emptyMap<String, String>()
        private val eventChannel = Channel<BlockEvent>(Channel.BUFFERED)

        val events: Flow<BlockEvent> = eventChannel.receiveAsFlow()

        init {
            // An unlinked device must not become selected again if the same id is linked later.
            viewModelScope.launch {
                linkedDevices.observeAll().collect { devices ->
                    phones = devices.associate { it.id to it.name }
                    sentLocks.keys.removeAll { it.first !in phones }
                    local.update { l ->
                        val gone =
                            l.selected is BlockTarget.Device && devices.none { BlockTarget.Device(it.id) == l.selected }
                        if (gone) l.copy(selected = BlockTarget.ThisPhone) else l
                    }
                }
            }
        }

        private val remote: Flow<Remote> =
            linkedDevices
                .observeAll()
                .flatMapLatest { devices ->
                    val targets = listOf<BlockTarget>(BlockTarget.ThisPhone) + devices.map { BlockTarget.Device(it.id) }
                    val perTarget =
                        combine(targets.map(blocks::observeByTarget)) { lists -> targets.zip(lists).toMap() }
                    combine(
                        perTarget,
                        installedApps.observeLaunchableApps(),
                        settings.settings,
                        lockedApps.observeAll(),
                        usage.today(),
                    ) { byTarget, installed, s, locked, today ->
                        Remote(devices, byTarget, installed, locked, today.apps.associateBy { it.pkg })
                    }
                }

        /** The apps, usage and locks of the selected child phone; empty while this phone is selected. */
        private val childView: Flow<ChildView> =
            local
                .map { it.selected }
                .distinctUntilChanged()
                .flatMapLatest { target ->
                    if (target is BlockTarget.Device) {
                        combine(
                            deviceBlocks.observeApps(target.deviceId).catch { emit(emptyList()) },
                            child.observe(target.deviceId),
                        ) { apps, usage -> ChildView(target.deviceId, apps, usage) }
                            .onEach(::settleSentLocks)
                    } else {
                        flowOf(ChildView())
                    }
                }

        private val blockingOff: Flow<Boolean> =
            observeBlockingOff(permissions, blocks, lockedApps, breaks, clock).onStart { emit(false) }

        val state: StateFlow<BlockUiState> =
            combine(remote, local, childView, blockingOff) { r, l, c, off ->
                val state = r.toState(l, c)
                state.copy(blockingOff = off && state.selected == BlockTarget.ThisPhone)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), BlockUiState(loading = true))

        fun selectTarget(target: BlockTarget) = local.update { it.copy(selected = target) }

        fun selectTab(tab: BlockTab) = local.update { it.copy(tab = tab) }

        /**
         * [onAllowed] runs once nothing stands in the way of the switch (at once unless the block is strict). Its
         * argument says that a block of this phone was switched on although nothing can enforce it.
         */
        fun setBlockEnabled(
            id: String,
            enabled: Boolean,
            onAllowed: (blockingOff: Boolean) -> Unit = {},
        ) {
            viewModelScope.launch {
                try {
                    strict.guard(
                        check = { blocks.get(id)?.let { gate.forBlock(it, it.copy(enabled = enabled)) } },
                        action = {
                            val here = state.value.selected == BlockTarget.ThisPhone
                            onAllowed(enabled && here && !canBlockNow(permissions.current()))
                            switchBlock(id, enabled)
                        },
                    )
                } catch (
                    @Suppress("TooGenericExceptionCaught") e: Exception,
                ) {
                    if (e is CancellationException) throw e
                    Timber.w(e, "Could not save the switch")
                    emit(BlockEvent.SwitchFailed)
                }
            }
        }

        private suspend fun switchBlock(
            id: String,
            enabled: Boolean,
        ) {
            switchMutex.withLock {
                var device: String? = null
                try {
                    val block = blocks.get(id) ?: return@withLock
                    device = block.target.deviceId()
                    if (device != null) {
                        // The child phone enforces the Firestore copy: send the switch there first.
                        if (!sendSwitch(device, block, enabled)) return@withLock
                    }
                    saveSwitch(block, enabled)
                } catch (
                    @Suppress("TooGenericExceptionCaught") e: Exception,
                ) {
                    if (e is CancellationException) throw e
                    Timber.w(e, "Could not save the switch")
                    emit(BlockEvent.SwitchFailed)
                    return@withLock
                }
                analytics.track(
                    AnalyticsEvents.BLOCK_TOGGLED,
                    mapOf(
                        AnalyticsEvents.Props.ENABLED to enabled,
                        AnalyticsEvents.Props.TARGET to if (device != null) "child" else "self",
                    ),
                )
            }
        }

        /** Queues the switch for the child phone [deviceId]; false, after telling the parent, when that fails. */
        private suspend fun sendSwitch(
            deviceId: String,
            block: Block,
            enabled: Boolean,
        ): Boolean {
            val sent = SentSwitch(previous = block.enabled)
            val inFlight = sentSwitches.getOrPut(block.id) { mutableListOf() }
            inFlight += sent
            return try {
                deviceBlocks.push(deviceId, block.copy(enabled = enabled)) {
                    switchRejected(deviceId, block.id, sent)
                }
                true
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                if (e is CancellationException) throw e
                Timber.w(e, "Could not send the switch to the child phone")
                inFlight -= sent
                tellAbout(deviceId, BlockEvent::ChildSwitchFailed)
                false
            }
        }

        /** Saves the switch here; a child phone that was already sent it is put back if this fails. */
        private suspend fun saveSwitch(
            block: Block,
            enabled: Boolean,
        ) {
            try {
                blocks.setEnabled(block.id, enabled)
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                if (e !is CancellationException) {
                    block.target.deviceId()?.let { deviceBlocks.push(it, block) }
                }
                throw e
            }
        }

        /** The server refused [sent]: the child phone never got it, so this phone must not show it. */
        private fun switchRejected(
            deviceId: String,
            blockId: String,
            sent: SentSwitch,
        ) {
            viewModelScope.launch {
                switchMutex.withLock {
                    val inFlight = sentSwitches[blockId] ?: return@withLock
                    val index = inFlight.indexOf(sent)
                    if (index < 0) return@withLock
                    inFlight.removeAt(index)
                    val newer = inFlight.getOrNull(index)
                    if (newer != null) {
                        // A newer switch decides what is shown; it now starts from the state before this one.
                        newer.previous = sent.previous
                    } else {
                        try {
                            blocks.setEnabled(blockId, sent.previous)
                        } catch (
                            @Suppress("TooGenericExceptionCaught") e: Exception,
                        ) {
                            if (e is CancellationException) throw e
                            Timber.w(e, "Could not undo the refused switch")
                        }
                    }
                    tellAbout(deviceId, BlockEvent::ChildSwitchFailed)
                }
            }
        }

        /**
         * Flips the manual lock (indefinite) of [pkg] on the target selected at the tap. Its current state is read
         * under a lock, so quick repeated taps alternate lock and unlock instead of repeating one.
         */
        fun toggleAppLock(pkg: String) {
            val target = state.value.selected
            viewModelScope.launch {
                lockMutex.withLock {
                    val deviceId = target.deviceId()
                    val locked =
                        if (deviceId == null) toggleHere(pkg, target) else toggleOnChild(deviceId, pkg)
                    if (locked == null) return@withLock
                    analytics.track(
                        AnalyticsEvents.QUICK_LOCK,
                        mapOf(
                            AnalyticsEvents.Props.ENABLED to locked,
                            AnalyticsEvents.Props.PACKAGE to pkg,
                            AnalyticsEvents.Props.TARGET to target.analyticsName(),
                        ),
                    )
                }
            }
        }

        /** Returns the new lock state on this phone; null when it could not be saved. */
        private suspend fun toggleHere(
            pkg: String,
            target: BlockTarget,
        ): Boolean? =
            try {
                val locked = lockedApps.observeByTarget(target).first().any { it.pkg == pkg }
                if (locked) lockedApps.unlock(pkg, target) else lockedApps.lock(pkg, target)
                !locked
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                if (e is CancellationException) throw e
                Timber.w(e, "Could not save the lock")
                emit(BlockEvent.LockFailed)
                null
            }

        /**
         * Sends the flipped lock to the child phone [deviceId] (it applies the command; a row kept only here would
         * never reach it). Returns what was sent; null when nothing was.
         */
        private suspend fun toggleOnChild(
            deviceId: String,
            pkg: String,
        ): Boolean? {
            if (deviceId !in phones) return null
            val key = deviceId to pkg
            return try {
                // Read for this phone, not from the screen, which may show another one by now.
                val reported = pkg in child.locked(deviceId)
                val last = sentLocks[key]
                // Until the child's state changes, the next tap flips what was just sent.
                val locked = !(if (last != null && last.reported == reported) last.locked else reported)
                val delivery = child.setLocked(deviceId, pkg, locked)
                val sent = SentLock(locked, reported)
                sentLocks[key] = sent
                viewModelScope.launch { follow(delivery, key, sent) }
                locked
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                if (e is CancellationException) throw e
                Timber.w(e, "Could not send the lock to the child phone")
                tellAbout(deviceId, BlockEvent::ChildUnreachable)
                null
            }
        }

        /** Reports a lock the child has not answered or that never arrived, as the Remote device screen does. */
        private suspend fun follow(
            delivery: Flow<DeliveryState>,
            key: Pair<String, String>,
            sent: SentLock,
        ) {
            delivery.collect {
                when (it) {
                    DeliveryState.OFFLINE -> {
                        tellAbout(key.first, BlockEvent::ChildOffline)
                    }

                    DeliveryState.FAILED, DeliveryState.EXPIRED -> {
                        if (sentLocks[key] === sent) sentLocks.remove(key)
                        tellAbout(key.first, BlockEvent::ChildUnreachable)
                    }

                    DeliveryState.PENDING, DeliveryState.DONE -> {
                        Unit
                    }
                }
            }
        }

        /** Forgets the sent locks the child's report now shows. */
        private fun settleSentLocks(view: ChildView) {
            sentLocks.entries.removeAll { (key, sent) ->
                key.first == view.deviceId && (key.second in view.usage.locked) == sent.locked
            }
        }

        /** Emits [event] with the phone's name; nothing for a phone that is no longer linked. */
        private fun tellAbout(
            deviceId: String,
            event: (String) -> BlockEvent,
        ) {
            phones[deviceId]?.let { emit(event(it)) }
        }

        fun editBlock(id: String) {
            val block =
                state.value.blocks
                    .firstOrNull { it.block.id == id }
                    ?.block ?: return
            emit(BlockEvent.EditBlock(id, block.target.deviceId()))
        }

        fun newBlock() = emit(BlockEvent.OpenWizard(state.value.selected.deviceId(), prefill = null))

        fun useTemplate(template: BlockTemplate) =
            emit(BlockEvent.OpenWizard(state.value.selected.deviceId(), template.id))

        /** What [useTemplate] opens the wizard with, for the current target and installed apps. */
        fun templatePrefill(template: BlockTemplate): TemplatePrefill =
            with(state.value) { template.prefill(selected, installedPackages) }

        private fun emit(event: BlockEvent) {
            viewModelScope.launch { eventChannel.send(event) }
        }

        private fun Remote.toState(
            l: LocalState,
            c: ChildView,
        ): BlockUiState {
            val targets =
                listOf(TargetUi(BlockTarget.ThisPhone, null, activeIn(BlockTarget.ThisPhone))) +
                    devices.map { TargetUi(BlockTarget.Device(it.id), it, activeIn(BlockTarget.Device(it.id))) }
            // A device that was unlinked while selected falls back to this phone.
            val selected = if (targets.any { it.target == l.selected }) l.selected else BlockTarget.ThisPhone
            val onChild = selected is BlockTarget.Device
            // Ignore a view left over from the previously selected phone.
            val c = if (c.deviceId == selected.deviceId()) c else ChildView()
            // A child's blocks are named by the apps it reported and measured by its usage, not this phone's.
            val shown = if (onChild) c.apps else installed
            val labels = shown.associate { it.pkg to it.label }
            val lockedHere =
                if (onChild) c.usage.locked else locked.filter { it.target == selected }.mapTo(hashSetOf()) { it.pkg }
            // A package the parent locked on the child that it did not report still gets a row, so it can be unlocked.
            val lockedOnly =
                if (onChild) {
                    lockedHere.filter { it !in labels }.map { AppInfo(it, fallbackAppLabel(it)) }
                } else {
                    emptyList()
                }
            val todayMins =
                if (onChild) c.usage.today.mapValues { it.value.first } else today.mapValues { it.value.mins }
            val opens =
                if (onChild) c.usage.today.mapValues { it.value.second } else today.mapValues { it.value.opens }
            val collator = Collator.getInstance()
            return BlockUiState(
                targets = targets,
                selected = selected,
                tab = l.tab,
                blocks =
                    blocksByTarget[selected].orEmpty().map { b ->
                        BlockRowUi(
                            block = b,
                            appLabels = b.apps.map { labels[it] ?: fallbackAppLabel(it) },
                            progress = blockProgress(b, todayMins),
                            // Of a category only what is installed: a removed app has no icon.
                            iconApps = (b.apps + b.categoryApps.filter { it in labels }).toList(),
                        )
                    },
                apps =
                    (shown + lockedOnly)
                        .map {
                            AppRowUi(it.pkg, it.label, todayMins[it.pkg] ?: 0, opens[it.pkg] ?: 0, it.pkg in lockedHere)
                        }.sortedWith(compareBy(collator) { it.label }),
                installedPackages = shown.mapTo(hashSetOf()) { it.pkg },
            )
        }

        private fun Remote.activeIn(target: BlockTarget) = blocksByTarget[target].orEmpty().count { it.enabled }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }

private fun BlockTarget.deviceId(): String? = (this as? BlockTarget.Device)?.deviceId
