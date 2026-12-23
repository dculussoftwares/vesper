@file:Suppress("MagicNumber", "LongMethod")

package com.dculus.vesper.feature.block

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.model.isFor
import com.dculus.vesper.core.ui.components.GlowCard
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.V5Card
import com.dculus.vesper.core.ui.theme.V5Gradients
import com.dculus.vesper.core.ui.theme.VesperTheme

private val WizardTypes = BlockType.entries

private val TypeTileHeight = 178.dp

private val TypeTileRadius = 32.dp

private fun BlockType.nameRes(): Int =
    when (this) {
        BlockType.LIMIT -> R.string.block_wizard_type_limit_name
        BlockType.CYCLE -> R.string.block_wizard_type_cycle_name
        BlockType.SCHEDULE -> R.string.block_wizard_type_schedule_name
        BlockType.NOW -> R.string.block_wizard_type_now_name
        BlockType.PAUSE -> R.string.block_wizard_type_pause_name
    }

private fun BlockType.descRes(): Int =
    when (this) {
        BlockType.LIMIT -> R.string.block_wizard_type_limit_desc
        BlockType.CYCLE -> R.string.block_wizard_type_cycle_desc
        BlockType.SCHEDULE -> R.string.block_wizard_type_schedule_desc
        BlockType.NOW -> R.string.block_wizard_type_now_desc
        BlockType.PAUSE -> R.string.block_wizard_type_pause_desc
    }

@Composable
internal fun TypeStep(
    state: WizardUiState,
    actions: WizardActions,
) {
    // Five tiles do not fit a phone: the CTA floats over them so it is always on screen, as on the apps step.
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            // The selection ring is drawn 6 dp outside its tile: keep room for it inside the list's clip.
            contentPadding =
                PaddingValues(start = ScreenPadding, end = ScreenPadding, top = 6.dp, bottom = CtaClearance),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val types = WizardTypes.filter { it.isFor(state.draft.target) }
            items(types.chunked(2), key = { it.first().name }) { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { type ->
                        TypeTile(
                            type = type,
                            selected = type == state.draft.type,
                            onClick = { actions.onPickType(type) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    // A last tile alone keeps the size of the others.
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        PillButton(
            text = ctaLabel(state),
            onClick = actions.onNext,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = ScreenPadding, vertical = 8.dp)
                    .fillMaxWidth()
                    .testTag(WIZARD_CTA_TAG),
            enabled = state.ready,
        )
    }
}

/** A 178 dp tile: white with ink text, or [V5Gradients.brand] with white text and a green shadow when selected. */
@Composable
private fun TypeTile(
    type: BlockType,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = VesperTheme.colors
    val textColor = if (selected) c.onGradient else c.ink
    val tileModifier =
        Modifier
            .fillMaxSize()
            .testTag(wizardTypeTag(type))
            .semantics { this.selected = selected }
    val content: @Composable ColumnScope.() -> Unit = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Box(
                Modifier
                    .size(30.dp)
                    .background(if (selected) c.onGradient else Color.Transparent, CircleShape)
                    .border(2.dp, textColor, CircleShape),
            )
        }
        Spacer(Modifier.weight(1f))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(type.nameRes()),
                style =
                    VesperTheme.type.body.copy(
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 21.sp,
                    ),
                color = textColor,
            )
            Text(
                stringResource(type.descRes()),
                style =
                    VesperTheme.type.body.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 17.sp,
                    ),
                color = textColor,
            )
        }
    }
    Box(
        modifier =
            modifier
                .height(TypeTileHeight)
                .then(
                    if (selected) {
                        Modifier.shadow(
                            14.dp,
                            RoundedCornerShape(TypeTileRadius),
                            clip = false,
                            ambientColor = c.green.copy(alpha = 0.6f),
                            spotColor = c.green.copy(alpha = 0.6f),
                        )
                    } else {
                        Modifier
                    },
                ),
    ) {
        if (selected) {
            GlowCard(
                V5Gradients.brand,
                tileModifier,
                radius = TypeTileRadius,
                padding = 16.dp,
                onClick = onClick,
                content = content,
            )
        } else {
            V5Card(tileModifier, radius = TypeTileRadius, padding = 16.dp, onClick = onClick, content = content)
        }
    }
}
