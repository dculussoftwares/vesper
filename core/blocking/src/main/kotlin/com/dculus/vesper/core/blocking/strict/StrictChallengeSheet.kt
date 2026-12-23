package com.dculus.vesper.core.blocking.strict

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dculus.vesper.core.model.EmergencyState
import com.dculus.vesper.core.model.Strictness
import com.dculus.vesper.core.ui.components.StrictChallengeContent
import com.dculus.vesper.core.ui.components.V5BottomSheet
import com.dculus.vesper.core.ui.theme.VesperTheme

/** The bottom sheet of [controller]'s challenge. Put it after the screen's own sheets so it opens above them. */
@Composable
fun StrictChallengeSheet(controller: StrictChallengeController) {
    val state by controller.state.collectAsStateWithLifecycle()
    // The sheet keeps showing the last challenge while it slides out.
    val last = remember { mutableStateOf<StrictChallengeState?>(null) }
    state?.let { last.value = it }
    V5BottomSheet(visible = state != null, onDismiss = controller::cancel) {
        last.value?.let {
            StrictChallengeContent(
                level = it.level,
                emergency = it.emergency,
                onPass = controller::pass,
                onStartEmergency = controller::startEmergency,
                onUseEmergency = controller::useEmergency,
                onCancel = controller::cancel,
            )
        }
    }
}

@Preview(widthDp = 390)
@Composable
internal fun StrictChallengeSheetPreview() {
    VesperTheme {
        V5BottomSheet(visible = true, onDismiss = {}) {
            StrictChallengeContent(Strictness.LOCKED, EmergencyState.None, {}, {}, {}, {})
        }
    }
}
