@file:Suppress("MagicNumber", "LongMethod")

package com.dculus.vesper.feature.block

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dculus.vesper.core.model.BlockSummary
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.model.CycleScope
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.LimitPeriod
import com.dculus.vesper.core.model.Strictness
import com.dculus.vesper.core.ui.components.DayChips
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.PillButtonVariant
import com.dculus.vesper.core.ui.components.SegmentedPill
import com.dculus.vesper.core.ui.components.SegmentedPillSize
import com.dculus.vesper.core.ui.components.StrictnessPicker
import com.dculus.vesper.core.ui.components.V5Card
import com.dculus.vesper.core.ui.components.categoryAppsText
import com.dculus.vesper.core.ui.text.blockSentence
import com.dculus.vesper.core.ui.text.commaList
import com.dculus.vesper.core.ui.theme.VesperTheme
import java.time.DayOfWeek

/** Edit mode only: the selected apps and a way back to the picker. */
@Composable
private fun AppsRow(
    state: WizardUiState,
    onClick: () -> Unit,
) {
    V5Card(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(WIZARD_APPS_ROW_TAG),
        radius = 30.dp,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.block_wizard_apps_row_title),
                    style = VesperTheme.type.label.copy(fontSize = 15.sp),
                    color = VesperTheme.colors.ink,
                )
                Text(
                    if (state.draft.categories.isNotEmpty()) {
                        chosenCategoriesText(state)
                    } else {
                        stringResource(
                            R.string.block_wizard_apps_row_detail,
                            pluralStringResource(
                                R.plurals.block_wizard_apps_row_count,
                                state.selectedCount,
                                state.selectedCount,
                            ),
                            LocalResources.current.commaList(state.appLabels),
                        )
                    },
                    style = VesperTheme.type.body,
                    color = VesperTheme.colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                stringResource(R.string.block_wizard_change),
                style = VesperTheme.type.label,
                color = VesperTheme.colors.ink,
            )
        }
    }
}

@Composable
private fun DeleteButton(onClick: () -> Unit) {
    PillButton(
        text = stringResource(R.string.block_delete_action),
        onClick = onClick,
        variant = PillButtonVariant.Text,
        textColor = VesperTheme.colors.destructive,
        modifier = Modifier.fillMaxWidth().testTag(WIZARD_DELETE_TAG),
    )
}

/** Step 3: the rule card of the chosen type, "Repeat on", the "Summary" card and the "Turn on block" button. */
@Composable
internal fun RulesStep(
    state: WizardUiState,
    actions: WizardActions,
    onDelete: () -> Unit,
) {
    val draft = state.draft
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = ScreenPadding, end = ScreenPadding, bottom = 16.dp)
                .testTag(WIZARD_RULES_TAG),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.editing) AppsRow(state, onClick = actions.onEditApps)
        RuleCard(state, actions)
        // Per-hour limits: day / hour switch under the ruler card.
        if (draft.type == BlockType.LIMIT) {
            SegmentedPill(
                options =
                    listOf(
                        stringResource(R.string.block_wizard_period_day),
                        stringResource(R.string.block_wizard_period_hour),
                    ),
                selectedIndex = if (draft.period == LimitPeriod.DAILY) 0 else 1,
                onSelect = { actions.onPeriod(if (it == 0) LimitPeriod.DAILY else LimitPeriod.HOURLY) },
                size = SegmentedPillSize.Small,
            )
        }
        // "Use, then lock": every app gets its own window (default), or all apps of the block share one.
        if (draft.type == BlockType.CYCLE) {
            SegmentedPill(
                options =
                    listOf(
                        stringResource(R.string.block_wizard_scope_per_app),
                        stringResource(R.string.block_wizard_scope_total),
                    ),
                selectedIndex = if (draft.cycleScope == CycleScope.PER_APP) 0 else 1,
                onSelect = { actions.onCycleScope(if (it == 0) CycleScope.PER_APP else CycleScope.TOTAL) },
                size = SegmentedPillSize.Small,
            )
        }
        if (draft.type != BlockType.NOW) {
            V5Card(Modifier.fillMaxWidth(), radius = 30.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        stringResource(R.string.block_wizard_repeat_on),
                        style = VesperTheme.type.label.copy(fontSize = 15.sp),
                        color = VesperTheme.colors.ink,
                    )
                    DayChips(
                        selected = DayOfWeek.entries.filterTo(hashSetOf()) { it in draft.days },
                        onSelectedChange = { set -> actions.onDays(DaysOfWeek.of(*set.toTypedArray())) },
                    )
                }
            }
        }
        if (draft.target == BlockTarget.ThisPhone) StrictCard(draft.strictness, actions.onStrictness)
        V5Card(Modifier.fillMaxWidth(), radius = 30.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.block_wizard_summary),
                    style = VesperTheme.type.label.copy(fontSize = 13.sp),
                    color = VesperTheme.colors.textSecondary,
                )
                Text(
                    LocalContext.current.blockSentence(
                        state.summary,
                        if (state.draft.categories.isEmpty()) null else chosenCategoriesText(state),
                    ),
                    style = VesperTheme.type.body.copy(fontSize = 19.sp, lineHeight = 26.sp),
                    color = VesperTheme.colors.ink,
                    modifier = Modifier.testTag(WIZARD_SUMMARY_TAG),
                )
            }
        }
        PillButton(
            text = ctaLabel(state),
            onClick = actions.onNext,
            modifier = Modifier.fillMaxWidth().testTag(WIZARD_CTA_TAG),
            enabled = state.ready && !state.saving,
            loading = state.saving,
        )
        if (state.editing && !state.saving) DeleteButton(onClick = onDelete)
    }
}

@Composable
private fun StrictCard(
    selected: Strictness,
    onSelect: (Strictness) -> Unit,
) {
    V5Card(Modifier.fillMaxWidth(), radius = 30.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                stringResource(R.string.block_wizard_strict),
                style = VesperTheme.type.label.copy(fontSize = 15.sp),
                color = VesperTheme.colors.ink,
            )
            StrictnessPicker(Strictness.entries, selected, onSelect)
        }
    }
}

@Composable
private fun chosenCategoriesText(state: WizardUiState): String =
    categoryAppsText(state.draft.categories, (state.draft.apps - state.coveredApps).size)
