@file:Suppress("MagicNumber", "LongMethod", "LongParameterList", "TooManyFunctions")

package com.dculus.vesper.feature.block

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.dculus.vesper.core.model.AppCategory
import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.model.CycleScope
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.LimitPeriod
import com.dculus.vesper.core.model.Strictness
import com.dculus.vesper.core.model.TimeRange
import com.dculus.vesper.core.ui.components.LoadingSpinner
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.PillButtonVariant
import com.dculus.vesper.core.ui.components.RoundIconButton
import com.dculus.vesper.core.ui.components.TargetTag
import com.dculus.vesper.core.ui.components.V5BottomSheet
import com.dculus.vesper.core.ui.icons.V5Icons
import com.dculus.vesper.core.ui.theme.V5Screen
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.dculus.vesper.core.ui.theme.v5NavigationBarPadding
import com.dculus.vesper.core.ui.theme.v5StatusBarPadding

const val WIZARD_BACK_TAG = "wizard_back"

const val WIZARD_CLOSE_TAG = "wizard_close"

const val WIZARD_TARGET_TAG = "wizard_target"

const val WIZARD_CTA_TAG = "wizard_cta"

const val WIZARD_RULES_TAG = "wizard_rules"

const val WIZARD_SUMMARY_TAG = "wizard_summary"

const val WIZARD_RULER_TAG = "wizard_ruler"

const val WIZARD_RANGE_TEXT_TAG = "wizard_range_text"

const val WIZARD_RANGE_CUSTOM_TAG = "wizard_range_custom"

const val WIZARD_DELETE_TAG = "wizard_delete"

const val WIZARD_DELETE_CONFIRM_TAG = "wizard_delete_confirm"

const val WIZARD_DELETE_KEEP_TAG = "wizard_delete_keep"

const val WIZARD_APPS_ROW_TAG = "wizard_apps_row"

const val WIZARD_DISCARD_TAG = "wizard_discard"

const val WIZARD_KEEP_EDITING_TAG = "wizard_keep_editing"

fun wizardPresetTag(preset: SchedulePreset): String = "wizard_preset_${preset.name.lowercase()}"

fun wizardTypeTag(type: BlockType): String = "wizard_type_${type.name.lowercase()}"

fun wizardAppTag(pkg: String): String = "wizard_app_$pkg"

/** Callbacks of the wizard; grouped so the screen stays a stateless function of [WizardUiState]. */
data class WizardActions(
    val onBack: () -> Unit = {},
    val onClose: () -> Unit = {},
    val onPickType: (BlockType) -> Unit = {},
    val onToggleApp: (String) -> Unit = {},
    val onToggleCategory: (AppCategory) -> Unit = {},
    val onNext: () -> Unit = {},
    val onFlipTarget: () -> Unit = {},
    val onPeriod: (LimitPeriod) -> Unit = {},
    val onMins: (Int) -> Unit = {},
    val onNow: (Int) -> Unit = {},
    val onPauseSecs: (Int) -> Unit = {},
    val onPreset: (SchedulePreset) -> Unit = {},
    val onDays: (DaysOfWeek) -> Unit = {},
    val onCycleValue: (Int) -> Unit = {},
    val onCycleEdit: (CycleEdit) -> Unit = {},
    val onCycleScope: (CycleScope) -> Unit = {},
    val onRange: (TimeRange) -> Unit = {},
    val onStrictness: (Strictness) -> Unit = {},
    val onDelete: () -> Unit = {},
    val onEditApps: () -> Unit = {},
    val onKeepEditing: () -> Unit = {},
    val onDiscard: () -> Unit = {},
)

internal val ScreenPadding = 14.dp

/** The block wizard (v5, V5_SPEC §5). */
@Composable
fun WizardScreen(
    state: WizardUiState,
    actions: WizardActions,
    modifier: Modifier = Modifier,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    V5Screen(darkContent = false, modifier = modifier) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .v5StatusBarPadding(extra = 10.dp)
                    .v5NavigationBarPadding(),
            verticalArrangement = Arrangement.spacedBy(VesperTheme.spacing.gap12),
        ) {
            WizardTopBar(actions.onBack, actions.onClose)
            WizardTitle(state, actions.onFlipTarget)
            Box(Modifier.weight(1f)) {
                if (state.ready) {
                    when (state.step) {
                        WIZARD_STEP_TYPE -> TypeStep(state, actions)
                        WIZARD_STEP_APPS -> AppsStep(state, actions)
                        else -> RulesStep(state, actions, onDelete = { confirmDelete = true })
                    }
                } else {
                    LoadingSpinner()
                }
            }
        }
    }
    V5BottomSheet(visible = state.confirmDiscard, onDismiss = actions.onKeepEditing) {
        DiscardSheetContent(onDiscard = actions.onDiscard, onKeep = actions.onKeepEditing)
    }
    V5BottomSheet(visible = confirmDelete, onDismiss = { confirmDelete = false }) {
        DeleteSheetContent(
            onDelete = {
                // A second tap while the sheet slides out must not delete twice.
                if (confirmDelete) {
                    confirmDelete = false
                    actions.onDelete()
                }
            },
            onKeep = { confirmDelete = false },
        )
    }
}

@Composable
private fun ColumnScope.DiscardSheetContent(
    onDiscard: () -> Unit,
    onKeep: () -> Unit,
) {
    Text(
        stringResource(R.string.block_discard_title),
        style = VesperTheme.type.title,
        color = VesperTheme.colors.ink,
    )
    Text(
        stringResource(R.string.block_discard_body),
        style = VesperTheme.type.body,
        color = VesperTheme.colors.textSecondary,
    )
    PillButton(
        text = stringResource(R.string.block_discard_confirm),
        onClick = onDiscard,
        modifier = Modifier.fillMaxWidth().testTag(WIZARD_DISCARD_TAG),
    )
    PillButton(
        text = stringResource(R.string.block_discard_keep),
        onClick = onKeep,
        variant = PillButtonVariant.Text,
        modifier = Modifier.fillMaxWidth().testTag(WIZARD_KEEP_EDITING_TAG),
    )
}

@Composable
private fun ColumnScope.DeleteSheetContent(
    onDelete: () -> Unit,
    onKeep: () -> Unit,
) {
    Text(
        stringResource(R.string.block_delete_title),
        style = VesperTheme.type.heading,
        color = VesperTheme.colors.ink,
    )
    Text(
        stringResource(R.string.block_delete_body),
        style = VesperTheme.type.body,
        color = VesperTheme.colors.textSecondary,
    )
    PillButton(
        text = stringResource(R.string.block_delete_confirm),
        onClick = onDelete,
        modifier = Modifier.fillMaxWidth().testTag(WIZARD_DELETE_CONFIRM_TAG),
    )
    PillButton(
        text = stringResource(R.string.block_delete_keep),
        onClick = onKeep,
        variant = PillButtonVariant.Text,
        modifier = Modifier.fillMaxWidth().testTag(WIZARD_DELETE_KEEP_TAG),
    )
}

@Composable
internal fun ctaLabel(state: WizardUiState): String =
    when (state.step) {
        WIZARD_STEP_RULES -> {
            stringResource(if (state.editing) R.string.block_wizard_cta_save else R.string.block_wizard_cta_turn_on)
        }

        WIZARD_STEP_APPS -> {
            if (!state.hasSelection) {
                stringResource(R.string.block_wizard_pick_one_app)
            } else if (state.selectedCount == 0) {
                stringResource(R.string.block_wizard_cta_continue)
            } else {
                pluralStringResource(R.plurals.block_wizard_cta_continue_apps, state.selectedCount, state.selectedCount)
            }
        }

        else -> {
            stringResource(R.string.block_wizard_cta_continue)
        }
    }

/** Back (one step earlier, or close on step 1) and close, two 46 dp round buttons. */
@Composable
private fun WizardTopBar(
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenPadding),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundIconButton(
            icon = V5Icons.back,
            contentDescription = stringResource(R.string.block_wizard_back),
            onClick = onBack,
            modifier = Modifier.testTag(WIZARD_BACK_TAG),
        )
        RoundIconButton(
            icon = V5Icons.close,
            contentDescription = stringResource(R.string.block_wizard_close),
            onClick = onClose,
            modifier = Modifier.testTag(WIZARD_CLOSE_TAG),
        )
    }
}

/** Step title with the red target tag, and the "Step n of 3" line. */
@Composable
private fun WizardTitle(
    state: WizardUiState,
    onFlipTarget: () -> Unit,
) {
    val c = VesperTheme.colors
    val titleRes =
        when (state.step) {
            WIZARD_STEP_TYPE -> R.string.block_wizard_step1_title
            WIZARD_STEP_APPS -> R.string.block_wizard_step2_title
            else -> R.string.block_wizard_step3_title
        }
    val targetName =
        state.targets
            .firstOrNull { it.target == state.draft.target }
            ?.device
            ?.name
            ?: stringResource(R.string.block_my_phone)
    Column(
        modifier =
            Modifier.fillMaxWidth().padding(
                start = ScreenPadding + 6.dp,
                end = ScreenPadding + 6.dp,
                top = 4.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(titleRes),
                style = VesperTheme.type.heading.copy(fontSize = 30.sp, letterSpacing = (-0.01).em),
                color = c.ink,
            )
            // An existing block cannot move to another phone, so its tag is only a label.
            TargetTag(
                name = targetName,
                modifier = Modifier.testTag(WIZARD_TARGET_TAG),
                onClick = if (state.editing) null else onFlipTarget,
            )
        }
        Text(
            stringResource(R.string.block_wizard_step_hint, state.step),
            style = VesperTheme.type.body.copy(fontSize = 14.sp),
            color = c.textSecondary,
        )
    }
}
