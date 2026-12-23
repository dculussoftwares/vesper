@file:Suppress("MagicNumber")

package com.dculus.vesper.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dculus.vesper.core.model.RulerScales
import com.dculus.vesper.core.model.v5BigValue
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.PillButtonVariant
import com.dculus.vesper.core.ui.components.TickRuler
import com.dculus.vesper.core.ui.components.TickRulerColors
import com.dculus.vesper.core.ui.text.bigValueUnit
import com.dculus.vesper.core.ui.text.ruleDuration
import com.dculus.vesper.core.ui.theme.VesperTheme

internal const val GOAL_SAVE_TAG = "home_goal_save"

/**
 * Body of the "Daily screen-time goal" sheet, laid out like [BreakSheetContent]: title, the big value with its unit,
 * a [TickRuler] (30 min to 8 h, step 15) and the solid ink save button. Put it inside a `V5BottomSheet`.
 */
@Composable
internal fun GoalSheetContent(
    mins: Int,
    onMinsChange: (Int) -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VesperTheme.colors
    val type = VesperTheme.type
    val big = v5BigValue(mins)
    val length = LocalResources.current.ruleDuration(mins)
    Column(
        // Scrolls on short screens, landscape and large font sizes so the save button stays reachable.
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(stringResource(R.string.goal_sheet_title), style = type.heading, color = colors.ink)
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier.clearAndSetSemantics { contentDescription = length },
        ) {
            Text(big.value, style = type.displayXL.copy(fontSize = 88.sp), color = colors.ink)
            Text(
                LocalResources.current.bigValueUnit(big),
                style = type.rule.copy(fontSize = 24.sp),
                color = colors.textSecondary,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        TickRuler(
            value = mins,
            onValueChange = onMinsChange,
            scale = RulerScales.Goal,
            colors = TickRulerColors.breakSheet(),
            contentDescription = stringResource(R.string.goal_sheet_ruler),
            valueDescription = length,
        )
        PillButton(
            text = stringResource(R.string.goal_sheet_save),
            onClick = onSave,
            variant = PillButtonVariant.Primary,
            modifier = Modifier.fillMaxWidth().testTag(GOAL_SAVE_TAG),
        )
    }
}

@Preview
@Composable
private fun GoalSheetContentPreview() {
    VesperTheme {
        GoalSheetContent(
            mins = 180,
            onMinsChange = {},
            onSave = {},
            modifier = Modifier.background(VesperTheme.colors.surfaceRaised).padding(18.dp),
        )
    }
}
