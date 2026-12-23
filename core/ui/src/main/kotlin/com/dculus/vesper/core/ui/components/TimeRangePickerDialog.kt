@file:Suppress("MagicNumber", "MatchingDeclarationName") // named for the dialog, not for its labels

package com.dculus.vesper.core.ui.components

import android.text.format.DateFormat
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.dculus.vesper.core.model.TimeRange
import com.dculus.vesper.core.ui.theme.VesperTheme
import java.time.LocalTime

/** The words of [TimeRangePickerDialog]; each feature passes its own string resources. */
data class TimeRangePickerLabels(
    val start: String,
    val end: String,
    val next: String,
    val set: String,
    val cancel: String,
    val sameTime: String,
)

/**
 * Themed time-range picker: pick the start, then the end. The dials are 12 h with AM/PM or 24 h, as the phone is
 * set. A range whose start equals its end never covers any time, so that choice is rejected with a hint.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeRangePickerDialog(
    initial: TimeRange,
    labels: TimeRangePickerLabels,
    onDismiss: () -> Unit,
    onConfirm: (TimeRange) -> Unit,
    modifier: Modifier = Modifier,
    confirmModifier: Modifier = Modifier,
) {
    val c = VesperTheme.colors
    val is24Hour = DateFormat.is24HourFormat(LocalContext.current)
    val startState = rememberTimePickerState(initial.start.hour, initial.start.minute, is24Hour)
    val endState = rememberTimePickerState(initial.end.hour, initial.end.minute, is24Hour)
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
                modifier
                    .clip(shape)
                    .background(c.surfaceRaised)
                    .border(1.dp, c.hairline, shape)
                    .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                if (editingEnd) labels.end else labels.start,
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
                    labels.sameTime,
                    style = VesperTheme.type.body.copy(fontSize = 13.sp),
                    color = c.destructive,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PillButton(
                    text = labels.cancel,
                    onClick = onDismiss,
                    variant = PillButtonVariant.Secondary,
                    size = PillButtonSize.Sheet,
                    modifier = Modifier.weight(1f),
                )
                PillButton(
                    text = if (editingEnd) labels.set else labels.next,
                    onClick = {
                        if (!editingEnd) {
                            editingEnd = true
                        } else if (start != end) {
                            onConfirm(TimeRange(start, end))
                        }
                    },
                    size = PillButtonSize.Sheet,
                    modifier = Modifier.weight(1f).then(confirmModifier),
                    enabled = !same,
                )
            }
        }
    }
}

@Preview
@Composable
private fun TimeRangePickerDialogPreview() {
    VesperTheme {
        TimeRangePickerDialog(
            initial = TimeRange.parse("21:00–07:00"),
            labels = TimeRangePickerLabels("From", "To", "Next", "Set", "Cancel", "Start and end must differ"),
            onDismiss = {},
            onConfirm = {},
        )
    }
}
