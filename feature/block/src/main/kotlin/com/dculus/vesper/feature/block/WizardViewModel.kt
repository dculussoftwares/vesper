package com.dculus.vesper.feature.block

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dculus.vesper.core.analytics.Analytics
import com.dculus.vesper.core.analytics.AnalyticsEvents
import com.dculus.vesper.core.analytics.NoAnalytics
import com.dculus.vesper.core.blocking.engine.canBlockNow
import com.dculus.vesper.core.blocking.permissions.PermissionsRepository
import com.dculus.vesper.core.blocking.strict.StrictChallenge
import com.dculus.vesper.core.blocking.strict.StrictChallengeController
import com.dculus.vesper.core.blocking.strict.StrictGate
import com.dculus.vesper.core.data.repository.BlockRepository
import com.dculus.vesper.core.data.repository.LinkedDevicesRepository
import com.dculus.vesper.core.model.AppCategory
import com.dculus.vesper.core.model.Block
import com.dculus.vesper.core.model.BlockDraft
import com.dculus.vesper.core.model.BlockSentence
import com.dculus.vesper.core.model.BlockSource
import com.dculus.vesper.core.model.BlockSummary
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.model.CycleScope
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.LimitPeriod
import com.dculus.vesper.core.model.LinkedDevice
import com.dculus.vesper.core.model.Strictness
import com.dculus.vesper.core.model.TimeRange
import com.dculus.vesper.core.model.fallbackAppLabel
import com.dculus.vesper.core.model.generatedBlockName
import com.dculus.vesper.core.model.isFor
import com.dculus.vesper.core.sync.ParentDeviceBlocks
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.util.UUID
import javax.inject.Inject

/** First wizard step (type). */
const val WIZARD_STEP_TYPE = 1

private const val TAG = "WizardViewModel"
private const val ARG_TARGET = "target"
private const val ARG_PREFILL = "prefill"
private const val ARG_BLOCK_ID = "blockId"

/** One "ON" pill: This phone or a linked child phone. */
data class WizardTargetUi(
    val target: BlockTarget,
    val device: LinkedDevice?,
    val enabled: Boolean,
)

/** Which half of a "use, then rest" block the dial edits (prototype `cycleEdit`). */
enum class CycleEdit { USE, REST }

data class WizardUiState(
    /** False until the app list loaded and the route prefill was applied. */
    val ready: Boolean = false,
    val step: Int = WIZARD_STEP_TYPE,
    val draft: BlockDraft = BlockDraft(),
    val apps: List<TargetApp> = emptyList(),
    val targets: List<WizardTargetUi> = listOf(WizardTargetUi(BlockTarget.ThisPhone, null, enabled = true)),
    val cycleEdit: CycleEdit = CycleEdit.USE,
    /** True while a save is in flight; further "Turn on block" taps are ignored. */
    val saving: Boolean = false,
    /** True when an existing block is being edited: the CTA reads "Save changes" and delete is offered. */
    val editing: Boolean = false,
    /** True while "Discard your changes?" is shown (back or close with unsaved edits). */
    val confirmDiscard: Boolean = false,
) {
    /** Apps of this phone that a chosen category covers; they cannot be unticked one by one. */
    val coveredApps: Set<String>
        get() =
            if (draft.target != BlockTarget.ThisPhone) {
                emptySet()
            } else {
                apps.filter { it.category in draft.categories }.mapTo(linkedSetOf()) { it.pkg }
            }

    val selectedCount: Int get() = (draft.apps + coveredApps).size

    /** Whether the apps step is done: an app, or a category (which may have no app yet). */
    val hasSelection: Boolean get() = draft.apps.isNotEmpty() || draft.categories.isNotEmpty()

    /** Display names of the selected apps, in selection order. */
    val appLabels: List<String>
        get() {
            val byPkg = apps.associate { it.pkg to it.label }
            return draft.apps.map { byPkg[it] ?: fallbackAppLabel(it) }
        }

    val summary: BlockSentence get() = BlockSummary.sentence(draft, appLabels)
}

/** The four schedule presets of step 3: Work 09:00–17:00, School 08:00–15:00, Night 22:00–07:00, Dinner 19:00–20:30. */
enum class SchedulePreset(
    val rangeText: String,
    val weekdays: Boolean,
) {
    Work("09:00–17:00", weekdays = true),
    School("08:00–15:00", weekdays = true),
    Night("22:00–07:00", weekdays = false),
    Dinner("19:00–20:30", weekdays = false),
    ;

    val range: TimeRange get() = TimeRange.parse(rangeText)
}

sealed interface WizardEvent {
    /** Leave the wizard. */
    data object Close : WizardEvent

    /** Continue was pressed on step 2 with no app selected. */
    data object PickAtLeastOneApp : WizardEvent

    /** A covered app was tapped: only [category] can take it out. */
    data class CoveredByCategory(
        val category: AppCategory,
        val appLabel: String,
    ) : WizardEvent

    /** The target tag was tapped but no child phone is linked: toast "Link a child's phone first". */
    data object NoLinkedPhone : WizardEvent

    /** Saving failed; the wizard stays open so nothing is lost. */
    data object SaveFailed : WizardEvent

    /**
     * The block was saved and turned on: go to the Block tab with [deviceId] (null = this phone) selected and toast
     * "[name] is on · [targetName]"; [targetName] null means "This phone". With [needsSetup] the block is on for this
     * phone but nothing can enforce it yet: no toast, open the permissions screen over the Block tab instead.
     */
    data class Saved(
        val deviceId: String?,
        val name: String,
        val targetName: String?,
        val edited: Boolean = false,
        val needsSetup: Boolean = false,
    ) : WizardEvent

    /** Saving an edit failed; the wizard stays open. */
    data object UpdateFailed : WizardEvent

    /** Deleting the block failed; the wizard stays open. */
    data object DeleteFailed : WizardEvent

    /** The block being edited was deleted: go to the Block tab with [deviceId] (null = this phone) selected. */
    data class Deleted(
        val deviceId: String?,
    ) : WizardEvent
}

/**
 * State of the 3-step block wizard. Created from the route (`target`, `prefill` = a [BlockTemplate] id); the draft's
 * defaults match the prototype `openWizard`. The rules of step 3 and the save belong to M4-03 to M4-05.
 */
@Suppress("TooManyFunctions")
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class WizardViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val targetApps: TargetAppsProvider,
        linkedDevices: LinkedDevicesRepository,
        private val blocks: BlockRepository,
        private val deviceBlocks: ParentDeviceBlocks,
        private val clock: Clock,
        strictGate: StrictGate,
        private val permissions: PermissionsRepository,
        private val analytics: Analytics = NoAnalytics,
    ) : ViewModel() {
        private val gate = strictGate

        /** Asks before a strict block is deleted or saved looser. */
        val strict: StrictChallengeController = strictGate.controller(viewModelScope)

        private val initialTarget: BlockTarget =
            savedStateHandle.get<String>(ARG_TARGET)?.let { BlockTarget.Device(it) } ?: BlockTarget.ThisPhone
        private val target = MutableStateFlow(initialTarget)
        private val rawPrefill: String? = savedStateHandle.get<String>(ARG_PREFILL)
        private val template: BlockTemplate? = BlockTemplate.fromId(rawPrefill)
        private val editId: String? = savedStateHandle.get<String>(ARG_BLOCK_ID)
        private var original: Block? = null

        private val mutableState = MutableStateFlow(WizardUiState(draft = BlockDraft(target = initialTarget)))
        val state: StateFlow<WizardUiState> = mutableState.asStateFlow()

        private val eventChannel = Channel<WizardEvent>(Channel.BUFFERED)
        val events: Flow<WizardEvent> = eventChannel.receiveAsFlow()

        init {
            if (editId == null) {
                analytics.track(
                    AnalyticsEvents.WIZARD_OPENED,
                    mapOf(
                        AnalyticsEvents.Props.TARGET to initialTarget.analyticsName(),
                        AnalyticsEvents.Props.TEMPLATE to template?.id,
                    ),
                )
            }
            viewModelScope.launch {
                // The first app list decides which template/default apps exist on this target.
                val first = targetApps.apps(initialTarget).first()
                if (editId != null) {
                    val block = blocks.get(editId)
                    if (block == null) {
                        eventChannel.send(WizardEvent.Close)
                        return@launch
                    }
                    original = block
                    target.value = block.target
                    mutableState.update {
                        it.copy(
                            ready = true,
                            apps = first,
                            draft = block.toDraft(),
                            step = WIZARD_STEP_RULES,
                            editing = true,
                        )
                    }
                } else {
                    mutableState.update { s -> applyPrefill(s, first) }
                }
                target.flatMapLatest { targetApps.apps(it) }.collect { apps ->
                    // An app that disappears (uninstalled) must not stay selected.
                    val available = apps.mapTo(hashSetOf()) { it.pkg }
                    mutableState.update { s ->
                        // An edited block keeps all its apps: saving must not silently drop an uninstalled one.
                        if (s.editing) {
                            s.copy(apps = apps)
                        } else {
                            s.copy(
                                apps = apps,
                                draft = s.draft.copy(apps = s.draft.apps.filterTo(linkedSetOf()) { it in available }),
                            )
                        }
                    }
                }
            }
            viewModelScope.launch {
                linkedDevices.observeAll().collect { devices ->
                    val pills =
                        listOf(WizardTargetUi(BlockTarget.ThisPhone, null, enabled = true)) +
                            devices.map { WizardTargetUi(BlockTarget.Device(it.id), it, enabled = true) }
                    mutableState.update { it.copy(targets = pills) }
                }
            }
        }

        private fun applyPrefill(
            current: WizardUiState,
            apps: List<TargetApp>,
        ): WizardUiState {
            val installed = apps.mapTo(hashSetOf()) { it.pkg }
            val prefill = template?.takeIf { it.type.isFor(initialTarget) }?.prefill(initialTarget, installed)
            if (prefill != null) {
                return current.copy(ready = true, apps = apps, draft = prefill.draft, step = prefill.startStep)
            }
            val draft = current.draft
            val available = draft.apps.filterTo(linkedSetOf()) { it in installed }
            return current.copy(ready = true, apps = apps, draft = draft.copy(apps = available))
        }

        /** An enabled "ON" pill: re-targets the draft; the default apps are re-resolved for the new target. */
        fun selectTarget(newTarget: BlockTarget) {
            val pill = mutableState.value.targets.firstOrNull { it.target == newTarget }
            if (pill == null || !pill.enabled || newTarget == mutableState.value.draft.target) return
            viewModelScope.launch {
                val installed = targetApps.apps(newTarget).first().mapTo(hashSetOf()) { it.pkg }
                mutableState.update { s ->
                    // Keep the type and step the user already chose; only the apps depend on the target.
                    val apps =
                        template?.prefill(newTarget, installed)?.draft?.apps
                            ?: BlockDraft().apps.filterTo(linkedSetOf()) { it in installed }
                    // A child's phone knows nothing of categories.
                    val categories =
                        s.draft.categories
                            .takeIf { newTarget == BlockTarget.ThisPhone }
                            .orEmpty()
                    val draft = s.draft.copy(target = newTarget, apps = apps, categories = categories)
                    if (draft.type.isFor(newTarget)) {
                        s.copy(draft = draft)
                    } else {
                        // The chosen type does not exist there: back to choosing one.
                        s.copy(draft = draft.copy(type = BlockDraft().type), step = WIZARD_STEP_TYPE)
                    }
                }
                target.value = newTarget
            }
        }

        /** Picking a type only selects it; "Continue" moves on to the apps. */
        fun pickType(type: BlockType) {
            if (!type.isFor(mutableState.value.draft.target)) return
            mutableState.update { it.copy(draft = it.draft.copy(type = type), cycleEdit = CycleEdit.USE) }
        }

        /** The red target tag: switches to the next phone, or says there is none to switch to. */
        fun flipTarget() {
            val s = mutableState.value
            val pills = s.targets.filter { it.enabled }
            if (pills.size < 2) {
                emit(WizardEvent.NoLinkedPhone)
                return
            }
            val index = pills.indexOfFirst { it.target == s.draft.target }
            selectTarget(pills[(index + 1) % pills.size].target)
        }

        fun toggleApp(pkg: String) {
            val current = mutableState.value
            if (pkg in current.coveredApps) {
                val app = current.apps.first { it.pkg == pkg }
                emit(WizardEvent.CoveredByCategory(checkNotNull(app.category), app.label))
                return
            }
            mutableState.update { s ->
                val apps = if (pkg in s.draft.apps) s.draft.apps - pkg else s.draft.apps + pkg
                s.copy(draft = s.draft.copy(apps = apps))
            }
        }

        /** A category card. Categories are only for this phone. */
        fun toggleCategory(category: AppCategory) =
            mutableState.update { s ->
                if (s.draft.target != BlockTarget.ThisPhone) return@update s
                val chosen = s.draft.categories
                val categories = if (category in chosen) chosen - category else chosen + category
                s.copy(draft = s.draft.copy(categories = categories))
            }

        /** The CTA: steps 1 and 2 advance (step 2 needs an app); step 3 saves the block and turns it on. */
        fun next() {
            val s = mutableState.value
            when {
                !s.ready || s.saving -> {
                    Unit
                }

                s.step >= WIZARD_STEP_APPS && !s.hasSelection -> {
                    emit(WizardEvent.PickAtLeastOneApp)
                }

                s.step < WIZARD_STEP_RULES -> {
                    mutableState.update { it.copy(step = it.step + 1) }
                    if (!s.editing) {
                        analytics.track(
                            AnalyticsEvents.WIZARD_STEP,
                            mapOf(AnalyticsEvents.Props.STEP to s.step + 1),
                        )
                    }
                }

                else -> {
                    save(s)
                }
            }
        }

        private fun newSource(): BlockSource =
            when {
                template != null -> BlockSource.TEMPLATE
                else -> BlockSource.MANUAL
            }

        private fun save(s: WizardUiState) {
            val old = original
            if (old == null || old.strictness == Strictness.OFF) {
                write(s)
                return
            }
            guarded(WizardEvent.UpdateFailed, action = { write(s) }) {
                val current = blocks.get(old.id) ?: old
                gate.forBlock(current, blockFor(s, current, clock.instant()))
            }
        }

        private fun guarded(
            failure: WizardEvent,
            action: () -> Unit,
            check: suspend () -> StrictChallenge?,
        ) {
            viewModelScope.launch {
                try {
                    strict.guard(check) { action() }
                } catch (
                    @Suppress("TooGenericExceptionCaught") e: Exception,
                ) {
                    if (e is CancellationException) throw e
                    Log.e(TAG, "Changing the block failed", e)
                    emit(failure)
                }
            }
        }

        private fun blockFor(
            s: WizardUiState,
            old: Block?,
            now: Instant,
        ): Block {
            val draft = s.draft
            return Block(
                id = old?.id ?: UUID.randomUUID().toString(),
                target = draft.target,
                type = draft.type,
                name = generatedBlockName(draft.type),
                apps = draft.apps,
                limitMins = draft.mins.takeIf { draft.type == BlockType.LIMIT },
                period = draft.period.takeIf { draft.type == BlockType.LIMIT },
                useMins = draft.use.takeIf { draft.type == BlockType.CYCLE },
                restMins = draft.rest.takeIf { draft.type == BlockType.CYCLE },
                cycleScope = draft.cycleScope.takeIf { draft.type == BlockType.CYCLE } ?: CycleScope.PER_APP,
                range = draft.range.takeIf { draft.type == BlockType.SCHEDULE },
                durationMins = draft.now.takeIf { draft.type == BlockType.NOW },
                startedAt = startedAtFor(draft, old, now),
                days = draft.days,
                enabled = old?.enabled ?: true,
                createdAt = old?.createdAt ?: now,
                source = old?.source ?: newSource(),
                // A child's blocks are controlled by the parent, so only this phone's can be strict.
                strictness = draft.strictness.takeIf { draft.target == BlockTarget.ThisPhone } ?: Strictness.OFF,
                pauseSecs = draft.pauseSecs.takeIf { draft.type == BlockType.PAUSE },
                categories = draft.categories.takeIf { draft.target == BlockTarget.ThisPhone }.orEmpty(),
            )
        }

        private fun write(s: WizardUiState) {
            if (mutableState.value.saving) return
            val draft = s.draft
            val old = original
            val block = blockFor(s, old, clock.instant())
            val device = s.targets.firstOrNull { it.target == draft.target }?.device
            val deviceId = (draft.target as? BlockTarget.Device)?.deviceId
            mutableState.update { it.copy(saving = true) }
            viewModelScope.launch {
                try {
                    sendToChildPhones(block, old)
                    blocks.upsert(block)
                    removeFromOldPhone(block, old)
                } catch (
                    @Suppress("TooGenericExceptionCaught") e: Exception,
                ) {
                    if (e is CancellationException) throw e
                    Log.e(TAG, "Saving the block failed", e)
                    mutableState.update { it.copy(saving = false) }
                    emit(if (old != null) WizardEvent.UpdateFailed else WizardEvent.SaveFailed)
                    return@launch
                }
                analytics.track(
                    if (old != null) AnalyticsEvents.BLOCK_EDITED else AnalyticsEvents.BLOCK_CREATED,
                    blockProperties(block) + (AnalyticsEvents.Props.TEMPLATE to template?.id),
                )
                eventChannel.send(
                    WizardEvent.Saved(
                        deviceId,
                        block.name,
                        if (deviceId == null) null else device?.name ?: deviceId,
                        edited = old != null,
                        needsSetup = deviceId == null && block.enabled && !canBlockNow(permissions.current()),
                    ),
                )
            }
        }

        /**
         * The child phone enforces what is in Firestore; queued at once, sent when online. An edit keeps the stored
         * on/off switch (the Remote screen may have flipped it).
         */
        private suspend fun sendToChildPhones(
            block: Block,
            old: Block?,
        ) {
            val deviceId = (block.target as? BlockTarget.Device)?.deviceId
            if (deviceId != null) {
                deviceBlocks.push(deviceId, block, preserveEnabled = old != null && old.target == block.target)
            }
        }

        /** Moved to another phone (or to this one): the old phone stops enforcing it, once the new copy is saved. */
        private suspend fun removeFromOldPhone(
            block: Block,
            old: Block?,
        ) {
            val oldDevice = (old?.target as? BlockTarget.Device)?.deviceId
            val deviceId = (block.target as? BlockTarget.Device)?.deviceId
            if (old != null && oldDevice != null && oldDevice != deviceId) deviceBlocks.remove(oldDevice, old.id)
        }

        /** Deletes the block being edited (the database cascades its cycle state and app rows). */
        fun deleteBlock() {
            val old = original?.takeIf { !mutableState.value.saving } ?: return
            if (old.strictness == Strictness.OFF) {
                delete(old)
            } else {
                guarded(WizardEvent.DeleteFailed, action = { delete(old) }) {
                    gate.forBlock(blocks.get(old.id) ?: old, null)
                }
            }
        }

        private fun delete(old: Block) {
            if (mutableState.value.saving) return
            mutableState.update { it.copy(saving = true) }
            viewModelScope.launch {
                try {
                    (old.target as? BlockTarget.Device)?.let { deviceBlocks.remove(it.deviceId, old.id) }
                    blocks.delete(old.id)
                } catch (
                    @Suppress("TooGenericExceptionCaught") e: Exception,
                ) {
                    if (e is CancellationException) throw e
                    Log.e(TAG, "Deleting the block failed", e)
                    mutableState.update { it.copy(saving = false) }
                    emit(WizardEvent.DeleteFailed)
                    return@launch
                }
                analytics.track(AnalyticsEvents.BLOCK_DELETED, blockProperties(old))
                eventChannel.send(WizardEvent.Deleted((old.target as? BlockTarget.Device)?.deviceId))
            }
        }

        fun setPeriod(period: LimitPeriod) = updateDraft { copy(period = period) }

        fun setMins(mins: Int) = updateDraft { copy(mins = mins) }

        fun setNow(mins: Int) = updateDraft { copy(now = mins) }

        fun setPauseSecs(secs: Int) = updateDraft { copy(pauseSecs = secs) }

        /** Sets the value of the half of the cycle dial that is being edited. */
        fun setCycleValue(mins: Int) =
            mutableState.update {
                it.copy(
                    draft =
                        if (it.cycleEdit ==
                            CycleEdit.USE
                        ) {
                            it.draft.copy(use = mins)
                        } else {
                            it.draft.copy(rest = mins)
                        },
                )
            }

        fun setCycleScope(scope: CycleScope) =
            mutableState.update { it.copy(draft = it.draft.copy(cycleScope = scope)) }

        fun selectCycleEdit(edit: CycleEdit) = mutableState.update { it.copy(cycleEdit = edit) }

        fun setRange(range: TimeRange) = updateDraft { copy(range = range) }

        fun setStrictness(strictness: Strictness) = updateDraft { copy(strictness = strictness) }

        /** A schedule preset card: sets the range, and Mon–Fri too for Work and School (V5_SPEC §5). */
        fun pickSchedulePreset(preset: SchedulePreset) =
            updateDraft {
                copy(range = preset.range, days = if (preset.weekdays) DaysOfWeek.WEEKDAYS else days)
            }

        /** The day chips of v5 report the whole new set (they keep at least one day on). */
        fun setDays(days: DaysOfWeek) = updateDraft { copy(days = days) }

        fun toggleDay(day: DayOfWeek) = updateDraft { copy(days = DaysOfWeek(days.mask xor (1 shl (day.value - 1)))) }

        private fun updateDraft(change: BlockDraft.() -> BlockDraft) =
            mutableState.update { it.copy(draft = it.draft.change()) }

        /**
         * Back: one step earlier, or close from step 1. An edit never walks back to the type step: from the apps
         * picker it returns to the rules, from the rules it closes.
         */
        fun back() {
            val s = mutableState.value
            when {
                s.editing && s.step == WIZARD_STEP_APPS -> mutableState.update { it.copy(step = WIZARD_STEP_RULES) }
                s.editing -> close()
                s.step > WIZARD_STEP_TYPE -> mutableState.update { it.copy(step = it.step - 1) }
                else -> emit(WizardEvent.Close)
            }
        }

        /** Leaves the wizard; an edit with unsaved changes asks first. */
        fun close() {
            val s = mutableState.value
            if (s.editing && !s.saving && s.draft != original?.toDraft()) {
                mutableState.update { it.copy(confirmDiscard = true) }
            } else {
                emit(WizardEvent.Close)
            }
        }

        fun keepEditing() = mutableState.update { it.copy(confirmDiscard = false) }

        fun discardChanges() {
            mutableState.update { it.copy(confirmDiscard = false) }
            emit(WizardEvent.Close)
        }

        /** The "Apps" row of an edit: opens the apps picker; Continue returns to the rules. */
        fun editApps() {
            if (mutableState.value.editing) mutableState.update { it.copy(step = WIZARD_STEP_APPS) }
        }

        private fun emit(event: WizardEvent) {
            viewModelScope.launch { eventChannel.send(event) }
        }
    }

private fun Block.toDraft(): BlockDraft {
    val defaults = BlockDraft()
    return BlockDraft(
        target = target,
        type = type,
        apps = apps.toCollection(linkedSetOf()),
        period = period ?: defaults.period,
        mins = limitMins ?: defaults.mins,
        use = useMins ?: defaults.use,
        rest = restMins ?: defaults.rest,
        cycleScope = cycleScope,
        range = range ?: defaults.range,
        now = durationMins ?: defaults.now,
        days = days,
        strictness = strictness,
        pauseSecs = pauseSecs ?: defaults.pauseSecs,
        categories = categories,
    )
}

/** An unchanged "block now" keeps its running window; a new or changed one starts at [now]. */
private fun startedAtFor(
    draft: BlockDraft,
    old: Block?,
    now: Instant,
): Instant? =
    when {
        draft.type != BlockType.NOW -> null
        old != null && old.type == BlockType.NOW && old.durationMins == draft.now -> old.startedAt
        else -> now
    }
