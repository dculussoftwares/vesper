package com.dculus.vesper.feature.block

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dculus.vesper.core.analytics.Analytics
import com.dculus.vesper.core.analytics.AnalyticsEvents
import com.dculus.vesper.core.analytics.NoAnalytics
import com.dculus.vesper.core.data.repository.BlockRepository
import com.dculus.vesper.core.data.repository.LinkedDevicesRepository
import com.dculus.vesper.core.data.repository.LockedAppsRepository
import com.dculus.vesper.core.data.repository.SettingsRepository
import com.dculus.vesper.core.model.AppInfo
import com.dculus.vesper.core.model.Block
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.LinkedDevice
import com.dculus.vesper.core.model.LockedApp
import com.dculus.vesper.core.model.fallbackAppLabel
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
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.Collator
import java.time.LocalDate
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
}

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
        private val analytics: Analytics = NoAnalytics,
    ) : ViewModel() {
        private val local = MutableStateFlow(LocalState())
        private val lockMutex = Mutex()

        /** Per child app: the lock last sent and what the child showed then. */
        private val sentLocks = mutableMapOf<Pair<String, String>, Pair<Boolean, Boolean>>()
        private val eventChannel = Channel<BlockEvent>(Channel.BUFFERED)

        val events: Flow<BlockEvent> = eventChannel.receiveAsFlow()

        init {
            // An unlinked device must not become selected again if the same id is linked later.
            viewModelScope.launch {
                linkedDevices.observeAll().collect { devices ->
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
                            child.observe(target.deviceId) { LocalDate.now().toString() },
                        ) { apps, usage -> ChildView(target.deviceId, apps, usage) }
                    } else {
                        flowOf(ChildView())
                    }
                }

        val state: StateFlow<BlockUiState> =
            combine(remote, local, childView) { r, l, c -> r.toState(l, c) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), BlockUiState(loading = true))

        fun selectTarget(target: BlockTarget) = local.update { it.copy(selected = target) }

        fun selectTab(tab: BlockTab) = local.update { it.copy(tab = tab) }

        fun setBlockEnabled(
            id: String,
            enabled: Boolean,
        ) {
            viewModelScope.launch {
                val device = (blocks.get(id)?.target as? BlockTarget.Device)?.deviceId
                if (device != null) {
                    // The child phone enforces the Firestore copy: send the switch there first.
                    val block = blocks.get(id) ?: return@launch
                    try {
                        deviceBlocks.push(device, block.copy(enabled = enabled))
                    } catch (
                        @Suppress("TooGenericExceptionCaught") e: Exception,
                    ) {
                        if (e is CancellationException) throw e
                        Log.w(TAG, "Could not send the switch to the child phone", e)
                        return@launch
                    }
                }
                blocks.setEnabled(id, enabled)
                analytics.track(
                    AnalyticsEvents.BLOCK_TOGGLED,
                    mapOf(
                        AnalyticsEvents.Props.ENABLED to enabled,
                        AnalyticsEvents.Props.TARGET to if (device != null) "child" else "self",
                    ),
                )
            }
        }

        /**
         * Flips the manual lock (indefinite) of [pkg] on the selected target. The current state is read from the
         * repository, under a lock, so quick repeated taps alternate lock and unlock instead of repeating one.
         */
        fun toggleAppLock(pkg: String) {
            val target = state.value.selected
            viewModelScope.launch {
                lockMutex.withLock {
                    val deviceId = target.deviceId()
                    val locked =
                        if (deviceId == null) {
                            lockedApps.observeByTarget(target).first().any { it.pkg == pkg }
                        } else {
                            val shown =
                                state.value.apps
                                    .firstOrNull { it.pkg == pkg }
                                    ?.locked ?: return@withLock
                            val sent = sentLocks[deviceId to pkg]
                            if (sent != null && sent.second == shown) sent.first else shown
                        }
                    if (deviceId != null) {
                        // The child phone applies a lock command; a row kept only here would never reach it.
                        try {
                            child.setLocked(deviceId, pkg, !locked)
                            // Until the child's state changes, the next tap flips what was just sent.
                            val shown =
                                state.value.apps
                                    .first { it.pkg == pkg }
                                    .locked
                            sentLocks[deviceId to pkg] = !locked to shown
                        } catch (
                            @Suppress("TooGenericExceptionCaught") e: Exception,
                        ) {
                            if (e is CancellationException) throw e
                            Log.w(TAG, "Could not send the lock to the child phone", e)
                            return@withLock
                        }
                    } else if (locked) {
                        lockedApps.unlock(pkg, target)
                    } else {
                        lockedApps.lock(pkg, target)
                    }
                    analytics.track(
                        AnalyticsEvents.QUICK_LOCK,
                        mapOf(
                            AnalyticsEvents.Props.ENABLED to !locked,
                            AnalyticsEvents.Props.PACKAGE to pkg,
                            AnalyticsEvents.Props.TARGET to target.analyticsName(),
                        ),
                    )
                }
            }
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
                        BlockRowUi(b, b.apps.map { labels[it] ?: fallbackAppLabel(it) }, blockProgress(b, todayMins))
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
            const val TAG = "BlockViewModel"
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }

private fun BlockTarget.deviceId(): String? = (this as? BlockTarget.Device)?.deviceId
