@file:Suppress("MagicNumber")

package com.dculus.vesper.feature.devices

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.dculus.vesper.core.model.TimeRange
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.PillButtonSize
import com.dculus.vesper.core.ui.components.PillButtonVariant
import com.dculus.vesper.core.ui.theme.VesperTheme
import java.time.LocalTime

internal const val BEDTIME_PICKER_TAG = "family_time_picker"
internal const val BEDTIME_PICKER_CONFIRM_TAG = "family_time_picker_confirm"

/**
 * Start and end of bedtime, on the same dials as the block wizard's time picker (feature modules do not depend on each
 * other, hence the copy). A range whose start equals its end never locks anything, so it cannot be set.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BedtimePickerDialog(
    initial: TimeRange,
    onDismiss: () -> Unit,
    onConfirm: (TimeRange) -> Unit,
) {
    val c = VesperTheme.colors
    val startState = rememberTimePickerState(initial.start.hour, initial.start.minute, is24Hour = false)
    val endState = rememberTimePickerState(initial.end.hour, initial.end.minute, is24Hour = false)
    var editingEnd by remember { mutableStateOf(false) }
    val start = LocalTime.of(startState.hour, startState.minute)
    val end = LocalTime.of(endState.hour, endState.minute)
    val same = editingEnd && start == end
    val shape = RoundedCornerShape(36.dp)
    val colors =
        TimePickerDefaults.colors(
            clockDialColor = c.track,
            clockDialSelectedContentColor = c.onGradient,
            clockDialUnselectedContentColor = c.ink,
            selectorColor = c.green,
            containerColor = c.surfaceRaised,
            periodSelectorBorderColor = c.hairline,
            timeSelectorSelectedContainerColor = c.green.copy(alpha = 0.16f),
            timeSelectorUnselectedContainerColor = c.track,
            timeSelectorSelectedContentColor = c.green,
            timeSelectorUnselectedContentColor = c.ink,
        )
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier
                    .clip(shape)
                    .background(c.surfaceRaised)
                    .border(1.dp, c.hairline, shape)
                    .padding(20.dp)
                    .testTag(BEDTIME_PICKER_TAG),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(
                    if (editingEnd) R.string.family_picker_end else R.string.family_picker_start,
                ),
                style = VesperTheme.type.label,
                color = c.textSecondary,
            )
            // The picker's selector boxes are 80dp tall and read displayLarge, which the v5 theme maps to 92sp.
            MaterialTheme(
                colorScheme = MaterialTheme.colorScheme,
                typography =
                    MaterialTheme.typography.copy(
                        displayLarge = MaterialTheme.typography.displayLarge.copy(fontSize = 48.sp, lineHeight = 56.sp),
                    ),
                shapes = MaterialTheme.shapes,
            ) {
                TimePicker(state = if (editingEnd) endState else startState, colors = colors)
            }
            if (same) {
                Text(
                    stringResource(R.string.family_picker_same_time),
                    style = VesperTheme.type.body.copy(fontSize = 13.sp),
                    color = c.destructive,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PillButton(
                    text = stringResource(R.string.family_picker_cancel),
                    onClick = onDismiss,
                    variant = PillButtonVariant.Secondary,
                    size = PillButtonSize.Sheet,
                    modifier = Modifier.weight(1f),
                )
                PillButton(
                    text =
                        stringResource(
                            if (editingEnd) R.string.family_picker_set else R.string.family_picker_next,
                        ),
                    onClick = {
                        if (!editingEnd) {
                            editingEnd = true
                        } else if (start != end) {
                            onConfirm(TimeRange(start, end))
                        }
                    },
                    size = PillButtonSize.Sheet,
                    modifier = Modifier.weight(1f).testTag(BEDTIME_PICKER_CONFIRM_TAG),
                    enabled = !same,
                )
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
internal fun BedtimePickerDialogPreview() {
    VesperTheme {
        BedtimePickerDialog(initial = TimeRange.parse("21:00–07:00"), onDismiss = {}, onConfirm = {})
    }
}
