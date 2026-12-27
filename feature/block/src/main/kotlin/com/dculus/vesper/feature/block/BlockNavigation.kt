@file:Suppress("TooManyFunctions") // The Block tab's whole navigation surface lives here.

package com.dculus.vesper.feature.block

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import com.dculus.vesper.core.blocking.strict.StrictChallengeSheet
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.navigation.Block
import com.dculus.vesper.core.navigation.BlockWizard
import com.dculus.vesper.core.ui.components.ToastController
import com.dculus.vesper.core.ui.components.V5ToastHost
import com.dculus.vesper.core.ui.components.categoryName
import com.dculus.vesper.core.ui.text.blockDisplayName
import kotlinx.coroutines.flow.MutableStateFlow
import com.dculus.vesper.core.ui.R as UiR

fun NavController.navigateToBlock(navOptions: NavOptions? = null) = navigate(Block, navOptions)

/** Opens the block wizard for [target] (a child device id, null = this phone), optionally from [prefill]. */
fun NavController.navigateToBlockWizard(
    target: String? = null,
    prefill: String? = null,
    navOptions: NavOptions? = null,
) = navigate(BlockWizard(target = target, prefill = prefill), navOptions)

/** Opens the wizard in edit mode, at step 3, for [blockId] on [target] (a child device id, null = this phone). */
fun NavController.navigateToBlockEditor(
    blockId: String,
    target: String? = null,
    navOptions: NavOptions? = null,
) = navigate(BlockWizard(target = target, blockId = blockId), navOptions)

/** Block tab. [onOpenWizard] opens the wizard for a target (child device id, null = this phone) and template. */
fun NavGraphBuilder.blockScreen(
    onOpenWizard: (target: String?, prefill: String?) -> Unit,
    /** Opens the wizard in edit mode for a block id on a target (child device id, null = this phone). */
    onEditBlock: (blockId: String, target: String?) -> Unit = { _, _ -> },
    /** The "Blocking is off" card's button: the permissions screen. */
    onFinishSetup: () -> Unit = {},
    /** Supplies the ViewModel; null uses Hilt. Lets navigation tests run without a Hilt application. */
    viewModelProvider: (@Composable () -> BlockViewModel)? = null,
) {
    composable<Block> { entry ->
        BlockRoute(
            onOpenWizard,
            viewModelProvider?.invoke() ?: hiltViewModel(),
            entry.savedStateHandle,
            onEditBlock,
            onFinishSetup,
        )
    }
}

private fun NavController.onWizard(): Boolean = currentDestination?.hasRoute<BlockWizard>() == true

/** Closes the wizard. A repeated call (double tap) is ignored once the wizard is gone. */
fun NavController.closeBlockWizard() {
    if (onWizard()) popBackStack()
}

/** Saved-state keys the wizard sets on the Block entry after "Turn on block": the target to select and the toast. */
internal const val SELECT_TARGET_KEY = "block_select_target"
internal const val SAVED_TOAST_KEY = "block_saved_toast"

/**
 * Leaves the wizard for the Block tab with [deviceId] (null = this phone) selected, and shows [message] there, if
 * any. Returns false, doing nothing, once the wizard is gone.
 */
fun NavController.finishBlockWizard(
    deviceId: String?,
    message: String?,
): Boolean {
    if (!onWizard()) return false
    // Opened from another tab there is no Block entry to pop to: replace the wizard, so Back does not reopen it.
    if (!popBackStack<Block>(inclusive = false)) navigate(Block) { popUpTo<BlockWizard> { inclusive = true } }
    runCatching { getBackStackEntry<Block>() }.getOrNull()?.savedStateHandle?.let {
        it[SELECT_TARGET_KEY] = deviceId.orEmpty()
        it[SAVED_TOAST_KEY] = message
    }
    return true
}

/** The 3-step block wizard, a sub-screen without a tab bar. */
fun NavGraphBuilder.blockWizardScreen(
    onClose: () -> Unit,
    onFinish: (deviceId: String?, message: String) -> Unit,
    /** A block of this phone was saved but nothing can enforce it yet. */
    onNeedsSetup: () -> Unit = {},
    /** Supplies the ViewModel; null uses Hilt. Lets navigation tests run without a Hilt application. */
    viewModelProvider: (@Composable () -> WizardViewModel)? = null,
) {
    composable<BlockWizard> {
        BlockWizardRoute(onClose, onFinish, viewModelProvider?.invoke() ?: hiltViewModel(), onNeedsSetup)
    }
}

@Composable
internal fun BlockRoute(
    onOpenWizard: (target: String?, prefill: String?) -> Unit,
    viewModel: BlockViewModel,
    savedStateHandle: SavedStateHandle? = null,
    onEditBlock: (blockId: String, target: String?) -> Unit = { _, _ -> },
    onFinishSetup: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val savedTarget by (
        savedStateHandle?.getStateFlow<String?>(SELECT_TARGET_KEY, null)
            ?: remember { MutableStateFlow(null) }
    ).collectAsStateWithLifecycle()
    val savedToast by (
        savedStateHandle?.getStateFlow<String?>(SAVED_TOAST_KEY, null)
            ?: remember { MutableStateFlow(null) }
    ).collectAsStateWithLifecycle()
    val toast = rememberToastController()
    LaunchedEffect(savedTarget, savedToast) {
        savedTarget?.let {
            viewModel.selectTarget(if (it.isEmpty()) BlockTarget.ThisPhone else BlockTarget.Device(it))
            savedStateHandle?.set(SELECT_TARGET_KEY, null)
        }
        savedToast?.let {
            toast.show(it)
            savedStateHandle?.set(SAVED_TOAST_KEY, null)
        }
    }
    val paused = stringResource(R.string.block_toast_paused)
    val turnedOn = stringResource(R.string.block_toast_on)
    val stillOff = stringResource(UiR.string.sf_blocking_off_title)
    val currentFinishSetup by rememberUpdatedState(onFinishSetup)
    val currentOpenWizard by rememberUpdatedState(onOpenWizard)
    val currentEditBlock by rememberUpdatedState(onEditBlock)
    val resources = LocalResources.current
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is BlockEvent.OpenWizard -> {
                    currentOpenWizard(event.target, event.prefill)
                }

                is BlockEvent.EditBlock -> {
                    currentEditBlock(event.blockId, event.target)
                }

                is BlockEvent.ChildUnreachable -> {
                    toast.show(resources.getString(R.string.block_toast_child_unreachable, event.device))
                }

                is BlockEvent.ChildOffline -> {
                    toast.show(resources.getString(R.string.block_toast_child_offline, event.device))
                }

                is BlockEvent.ChildSwitchFailed -> {
                    toast.show(resources.getString(R.string.block_toast_child_switch_failed, event.device))
                }

                BlockEvent.SwitchFailed -> {
                    toast.show(resources.getString(R.string.block_toast_switch_failed))
                }

                BlockEvent.LockFailed -> {
                    toast.show(resources.getString(R.string.block_toast_lock_failed))
                }
            }
        }
    }
    val actions =
        remember(viewModel) {
            BlockActions(
                onSelectTarget = viewModel::selectTarget,
                onNewBlock = viewModel::newBlock,
                onSelectTab = viewModel::selectTab,
                onSetEnabled = { id, enabled ->
                    viewModel.setBlockEnabled(id, enabled) { blockingOff ->
                        toast.show(
                            when {
                                blockingOff -> stillOff
                                enabled -> turnedOn
                                else -> paused
                            },
                        )
                    }
                },
                onFinishSetup = { currentFinishSetup() },
                onEdit = viewModel::editBlock,
                onTemplate = viewModel::useTemplate,
                onToggleAppLock = viewModel::toggleAppLock,
            )
        }
    Box(Modifier.fillMaxSize()) {
        BlockScreen(state, actions)
        V5ToastHost(toast)
        StrictChallengeSheet(viewModel.strict)
    }
}

@Composable
internal fun BlockWizardRoute(
    onClose: () -> Unit,
    onFinish: (deviceId: String?, message: String) -> Unit,
    viewModel: WizardViewModel,
    onNeedsSetup: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val currentClose by rememberUpdatedState(onClose)
    val currentSaved by rememberUpdatedState(onFinish)
    val currentNeedsSetup by rememberUpdatedState(onNeedsSetup)
    val toast = rememberToastController()
    val pickOneApp = stringResource(R.string.block_wizard_pick_one_app)
    val linkFirst = stringResource(R.string.block_wizard_link_first)
    val saveFailed = stringResource(R.string.block_wizard_save_failed)
    val deleted = stringResource(R.string.block_deleted)
    val updateFailed = stringResource(R.string.block_wizard_update_failed)
    val deleteFailed = stringResource(R.string.block_delete_failed)
    val resources = LocalResources.current
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                WizardEvent.Close -> {
                    currentClose()
                }

                WizardEvent.PickAtLeastOneApp -> {
                    toast.show(pickOneApp)
                }

                is WizardEvent.CoveredByCategory -> {
                    toast.show(
                        resources.getString(
                            R.string.block_category_covered,
                            event.appLabel,
                            categoryName(resources, event.category),
                        ),
                    )
                }

                WizardEvent.NoLinkedPhone -> {
                    toast.show(linkFirst)
                }

                WizardEvent.SaveFailed -> {
                    toast.show(saveFailed)
                }

                is WizardEvent.Saved -> {
                    val message =
                        when {
                            event.edited -> {
                                resources.getString(
                                    R.string.block_wizard_saved_changes,
                                    resources.blockDisplayName(event.name),
                                )
                            }

                            event.targetName == null -> {
                                resources.getString(R.string.block_toast_on)
                            }

                            else -> {
                                resources.getString(R.string.block_wizard_sent, event.targetName)
                            }
                        }
                    if (event.needsSetup) currentNeedsSetup() else currentSaved(event.deviceId, message)
                }

                WizardEvent.UpdateFailed -> {
                    toast.show(updateFailed)
                }

                WizardEvent.DeleteFailed -> {
                    toast.show(deleteFailed)
                }

                is WizardEvent.Deleted -> {
                    currentSaved(event.deviceId, deleted)
                }
            }
        }
    }
    BackHandler(onBack = viewModel::back)
    val actions =
        remember(viewModel) {
            WizardActions(
                onBack = viewModel::back,
                onClose = viewModel::close,
                onPickType = viewModel::pickType,
                onToggleApp = viewModel::toggleApp,
                onToggleCategory = viewModel::toggleCategory,
                onNext = viewModel::next,
                onFlipTarget = viewModel::flipTarget,
                onPeriod = viewModel::setPeriod,
                onMins = viewModel::setMins,
                onNow = viewModel::setNow,
                onPauseSecs = viewModel::setPauseSecs,
                onPreset = viewModel::pickSchedulePreset,
                onDays = viewModel::setDays,
                onCycleValue = viewModel::setCycleValue,
                onCycleEdit = viewModel::selectCycleEdit,
                onCycleScope = viewModel::setCycleScope,
                onRange = viewModel::setRange,
                onStrictness = viewModel::setStrictness,
                onDelete = viewModel::deleteBlock,
                onEditApps = viewModel::editApps,
                onKeepEditing = viewModel::keepEditing,
                onDiscard = viewModel::discardChanges,
            )
        }
    Box(Modifier.fillMaxSize()) {
        WizardScreen(state, actions)
        V5ToastHost(toast, bottomOffset = 24.dp)
        StrictChallengeSheet(viewModel.strict)
    }
}

@Composable
private fun rememberToastController(): ToastController {
    val scope = rememberCoroutineScope()
    return remember(scope) { ToastController(scope) }
}
