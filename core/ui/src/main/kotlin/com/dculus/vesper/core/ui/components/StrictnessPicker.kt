@file:Suppress("MagicNumber")

package com.dculus.vesper.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dculus.vesper.core.model.Strictness
import com.dculus.vesper.core.ui.R
import com.dculus.vesper.core.ui.theme.VesperTheme

fun strictnessTag(strictness: Strictness): String = "strictness_${strictness.name.lowercase()}"

private fun Strictness.labelRes(): Int =
    when (this) {
        Strictness.OFF -> R.string.strictness_off
        Strictness.WAIT -> R.string.strictness_wait
        Strictness.TYPE -> R.string.strictness_type
        Strictness.LOCKED -> R.string.strictness_locked
    }

private fun Strictness.explanationRes(): Int =
    when (this) {
        Strictness.OFF -> R.string.strictness_off_explanation
        Strictness.WAIT -> R.string.strictness_wait_explanation
        Strictness.TYPE -> R.string.strictness_type_explanation
        Strictness.LOCKED -> R.string.strictness_locked_explanation
    }

/** One chip per option, wrapping on narrow screens and large fonts, and a line about the selected one. */
@Composable
fun StrictnessPicker(
    options: List<Strictness>,
    selected: Strictness,
    onSelect: (Strictness) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VesperTheme.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(
            Modifier.semantics { }.selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { option ->
                val on = option == selected
                Box(
                    Modifier
                        .testTag(strictnessTag(option))
                        .heightIn(min = 48.dp)
                        .clip(VesperTheme.shapes.pill)
                        .background(if (on) colors.ink else colors.background)
                        .selectable(selected = on, role = Role.RadioButton) { onSelect(option) }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(option.labelRes()),
                        style = VesperTheme.type.label,
                        color = if (on) colors.onGradient else colors.ink,
                    )
                }
            }
        }
        Text(
            stringResource(selected.explanationRes()),
            style = VesperTheme.type.body,
            color = colors.textSecondary,
        )
    }
}

@Preview(widthDp = 390)
@Composable
internal fun StrictnessPickerPreview() {
    V5PreviewSurface(gradient = false) {
        StrictnessPicker(Strictness.entries, Strictness.WAIT, onSelect = {})
    }
}
