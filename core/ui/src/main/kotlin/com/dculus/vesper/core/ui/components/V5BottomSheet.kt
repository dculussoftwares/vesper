@file:Suppress("MagicNumber")

package com.dculus.vesper.core.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.dculus.vesper.core.ui.theme.V5ContentMaxWidth
import com.dculus.vesper.core.ui.theme.V5Easing
import com.dculus.vesper.core.ui.theme.V5_SHEET_DURATION_MS
import com.dculus.vesper.core.ui.theme.VesperTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

const val V5_SHEET_SCRIM_TAG = "v5_sheet_scrim"
const val V5_SHEET_PANEL_TAG = "v5_sheet_panel"

private const val SCRIM_ALPHA = 0.4f
private const val DISMISS_DRAG_FRACTION = 0.3f
private const val DISMISS_FLING_VELOCITY = 1200f
private const val SNAP_BACK_MILLIS = 200
private val HandleWidth = 40.dp
private val HandleHeight = 5.dp
private val SheetTopPadding = 12.dp
private val SheetHorizontalPadding = 18.dp
private val SheetBottomPadding = 34.dp

/**
 * Whether a drag-down that ended at [offsetPx] (of a sheet [heightPx] tall) with a downward [velocityPxPerSec]
 * dismisses the sheet: dragged past 30% of its height, or flung down fast. Anything else snaps back.
 */
internal fun shouldDismissSheetDrag(
    offsetPx: Float,
    heightPx: Float,
    velocityPxPerSec: Float,
): Boolean = offsetPx > heightPx * DISMISS_DRAG_FRACTION || (offsetPx > 0f && velocityPxPerSec > DISMISS_FLING_VELOCITY)

/**
 * v5 modal bottom sheet: slides up in 300 ms (`cubic-bezier(.2,.8,.2,1)`) over an ink scrim at 40%. Top radius 40,
 * `surfaceRaised`, a 40 × 5 hairline handle, padding 12 / 18 / 34 + the navigation-bar inset. A scrim tap, system back
 * and a drag down all call [onDismiss] (once, even if several arrive during the exit animation); the sheet stays in
 * composition until its exit animation has finished.
 *
 * @param contentSpacing gap between the handle and the content blocks (14 dp; the accessibility sheet uses 12 dp).
 */
@Composable
fun V5BottomSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    contentSpacing: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = remember { MutableTransitionState(false) }
    state.targetState = visible
    val scope = rememberCoroutineScope()
    val latch = remember { DismissLatch() }
    // Keep the dialog until the exit has finished, also when the sheet is closed before its entrance completed
    // (then current and target are both false, but the transition is still running).
    if (state.currentState || state.targetState || !state.isIdle) {
        // Ignore taps/back while the exit animation runs, and a second event in the same frame, so the caller is
        // notified once. If the caller keeps the sheet open, the latch re-arms after a frame.
        val dismissOnce = {
            if (state.targetState && !latch.fired) {
                latch.fired = true
                onDismiss()
                scope.launch {
                    withFrameNanos {}
                    latch.fired = false
                }
            }
        }
        Dialog(
            onDismissRequest = dismissOnce,
            properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
        ) {
            // The custom scrim is the only dimming; drop the dialog window's own dim.
            (LocalView.current.parent as? DialogWindowProvider)?.window?.setDimAmount(0f)
            V5SheetLayout(state, dismissOnce, contentSpacing, modifier, content)
        }
    }
}

private class SnapBack {
    var job: Job? = null
}

private class DismissLatch {
    var fired = false
}

@Composable
private fun V5SheetLayout(
    state: MutableTransitionState<Boolean>,
    onDismiss: () -> Unit,
    contentSpacing: Dp,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = VesperTheme.colors
    val slide = tween<IntOffset>(V5_SHEET_DURATION_MS, easing = V5Easing)
    val fade = tween<Float>(V5_SHEET_DURATION_MS, easing = V5Easing)
    Box(modifier.fillMaxSize()) {
        AnimatedVisibility(visibleState = state, enter = fadeIn(fade), exit = fadeOut(fade)) {
            Box(
                Modifier
                    .fillMaxSize()
                    .testTag(V5_SHEET_SCRIM_TAG)
                    .background(colors.ink.copy(alpha = SCRIM_ALPHA))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
        }
        AnimatedVisibility(
            visibleState = state,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(slide) { it },
            exit = slideOutVertically(slide) { it },
        ) {
            DraggablePanel(onDismiss, { state.targetState }, contentSpacing, content)
        }
    }
}

@Composable
private fun DraggablePanel(
    onDismiss: () -> Unit,
    isTargetVisible: () -> Boolean,
    contentSpacing: Dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    // Drag deltas are applied synchronously; only the release snap-back animates (and a new drag cancels it).
    var dragPx by remember { mutableFloatStateOf(0f) }
    val snapBack = remember { SnapBack() }
    var heightPx by remember { mutableIntStateOf(0) }
    // Only downwards: the sheet never lifts off its resting position.
    val dragState = rememberDraggableState { delta -> dragPx = (dragPx + delta).coerceAtLeast(0f) }
    val settle = {
        snapBack.job =
            scope.launch {
                animate(dragPx, 0f, animationSpec = tween(SNAP_BACK_MILLIS, easing = V5Easing)) { value, _ ->
                    dragPx = value
                }
            }
    }
    V5SheetSurface(
        modifier =
            Modifier
                .testTag(V5_SHEET_PANEL_TAG)
                .onSizeChanged { heightPx = it.height }
                .offset { IntOffset(0, dragPx.roundToInt()) },
        contentSpacing = contentSpacing,
        interactionModifier =
            Modifier
                // Consume taps on the panel so they never reach the scrim (no click semantics).
                .pointerInput(Unit) { detectTapGestures { } }
                .draggable(
                    state = dragState,
                    orientation = Orientation.Vertical,
                    onDragStarted = { snapBack.job?.cancel() },
                    onDragStopped = { velocity ->
                        if (shouldDismissSheetDrag(dragPx, heightPx.toFloat(), velocity)) {
                            onDismiss()
                            // A caller that keeps the sheet open must not be left with a displaced panel.
                            snapBack.job =
                                scope.launch {
                                    withFrameNanos {}
                                    withFrameNanos {}
                                    if (isTargetVisible()) settle()
                                }
                        } else {
                            settle()
                        }
                    },
                ).semantics {
                    dismiss {
                        onDismiss()
                        true
                    }
                },
        content = content,
    )
}

/**
 * The sheet surface shared by [DraggablePanel] and the previews: `surfaceRaised` panel with the sheet's top radius,
 * the handle and the 12 / 18 / 34 padding plus the navigation-bar inset. [modifier] is applied before the clip
 * (size, offset), [interactionModifier] after the background.
 */
@Composable
private fun V5SheetSurface(
    contentSpacing: Dp,
    modifier: Modifier = Modifier,
    interactionModifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .widthIn(max = V5ContentMaxWidth)
            .fillMaxWidth()
            .clip(VesperTheme.shapes.sheet)
            .background(VesperTheme.colors.surfaceRaised)
            .then(interactionModifier)
            .navigationBarsPadding()
            .padding(start = SheetHorizontalPadding, end = SheetHorizontalPadding, top = SheetTopPadding)
            .padding(bottom = SheetBottomPadding),
        verticalArrangement = Arrangement.spacedBy(contentSpacing),
    ) {
        SheetHandle(Modifier.align(Alignment.CenterHorizontally))
        content()
    }
}

@Composable
private fun SheetHandle(modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(HandleWidth, HandleHeight)
            .clip(RoundedCornerShape(percent = 50))
            .background(VesperTheme.colors.hairline),
    )
}

@Preview(widthDp = 390, heightDp = 420)
@Composable
internal fun V5BottomSheetPreview() {
    VesperTheme {
        Box(Modifier.fillMaxSize().background(VesperTheme.colors.background)) {
            Box(Modifier.fillMaxSize().background(VesperTheme.colors.ink.copy(alpha = SCRIM_ALPHA)))
            V5SheetSample(Modifier.align(Alignment.BottomCenter))
        }
    }
}

/** Static sheet panel as in the "Take a break" sheet header, used by previews and screenshot tests. */
@Composable
internal fun V5SheetSample(modifier: Modifier = Modifier) {
    V5SheetSurface(contentSpacing = 14.dp, modifier = modifier) {
        Text("Sheet title", style = VesperTheme.type.heading, color = VesperTheme.colors.ink)
        Text(
            "Every app locks except calls, texts, the built-in clock and your always-allowed apps.",
            style = VesperTheme.type.body,
            color = VesperTheme.colors.textSecondary,
        )
    }
}
