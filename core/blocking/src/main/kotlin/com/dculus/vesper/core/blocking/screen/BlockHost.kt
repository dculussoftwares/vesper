package com.dculus.vesper.core.blocking.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.dculus.vesper.core.blocking.evaluator.BlockReason
import com.dculus.vesper.core.blocking.evaluator.Decision
import kotlinx.coroutines.delay
import java.time.Clock
import java.time.Instant

private const val TICK_MS = 1000L

/**
 * [BlockScreen] wired to a [BlockDecisionSource]: re-evaluates every second, updates the countdown and calls
 * [onAllow] once the decision turns to Allow. Shared by [BlockActivity] and the accessibility-overlay fallback.
 */
@Composable
internal fun BlockHost(
    request: BlockRequest,
    decisionSource: BlockDecisionSource,
    clock: Clock,
    extras: BlockScreenExtras?,
    onGoHome: () -> Unit,
    onAllow: () -> Unit,
    onOpenApp: () -> Unit,
) {
    var decision by remember(request) { mutableStateOf<Decision>(request.decision) }
    var now by remember(request) { mutableStateOf(clock.instant()) }
    val allow by rememberUpdatedState(onAllow)
    val cycleRule by produceState<CycleRuleMins?>(null, request) {
        value =
            decisionSource.cycleRule(request.decision.blockId)
    }
    LaunchedEffect(request) {
        while (true) {
            now = clock.instant()
            decision = decisionSource.current(request.pkg, request.decision, now)
            // A block that ends with only a pause left is over: the pause comes when the app is opened.
            if (decision is Decision.Allow || (decision.isPause() && !request.decision.isPause())) {
                allow()
                return@LaunchedEffect
            }
            delay(TICK_MS)
        }
    }
    val block = decision as? Decision.Block ?: return
    if (block.isPause()) {
        PauseHost(
            request = request,
            onDontOpen = {
                decisionSource.answerPause(request.pkg, false)
                onGoHome()
            },
            onOpen = {
                decisionSource.answerPause(request.pkg, true)
                onOpenApp()
            },
        )
        return
    }
    BlockScreen(
        pkg = request.pkg,
        appLabel = request.appLabel,
        reason = block.reason,
        timeLine = timeLineFor(block, now),
        onGoHome = onGoHome,
        cycleRule = cycleRule,
        extraActions = { extras?.Content(request.pkg, block, Modifier) },
    )
}

private fun Decision.isPause(): Boolean = this is Decision.Block && reason == BlockReason.PAUSE
