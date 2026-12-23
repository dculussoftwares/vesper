package com.dculus.vesper.feature.devices

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.dculus.vesper.core.model.TimeRange
import com.dculus.vesper.core.ui.components.TimeRangePickerDialog
import com.dculus.vesper.core.ui.components.TimeRangePickerLabels
import com.dculus.vesper.core.ui.theme.VesperTheme

internal const val BEDTIME_PICKER_TAG = "family_time_picker"
internal const val BEDTIME_PICKER_CONFIRM_TAG = "family_time_picker_confirm"

/** Start and end of bedtime. */
@Composable
internal fun BedtimePickerDialog(
    initial: TimeRange,
    onDismiss: () -> Unit,
    onConfirm: (TimeRange) -> Unit,
) {
    TimeRangePickerDialog(
        initial = initial,
        labels =
            TimeRangePickerLabels(
                start = stringResource(R.string.family_picker_start),
                end = stringResource(R.string.family_picker_end),
                next = stringResource(R.string.family_picker_next),
                set = stringResource(R.string.family_picker_set),
                cancel = stringResource(R.string.family_picker_cancel),
                sameTime = stringResource(R.string.family_picker_same_time),
            ),
        onDismiss = onDismiss,
        onConfirm = onConfirm,
        modifier = Modifier.testTag(BEDTIME_PICKER_TAG),
        confirmModifier = Modifier.testTag(BEDTIME_PICKER_CONFIRM_TAG),
    )
}

@Preview
@Composable
internal fun BedtimePickerDialogPreview() {
    VesperTheme {
        BedtimePickerDialog(initial = TimeRange.parse("21:00–07:00"), onDismiss = {}, onConfirm = {})
    }
}
