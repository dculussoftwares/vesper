package com.dculus.vesper.review

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay

/** How long Home has to be on screen first: never the instant it appears, or while the app is still settling. */
internal const val REVIEW_CALM_MILLIS = 3_000L

/**
 * Calls [ask] each time Home has been resumed for [REVIEW_CALM_MILLIS]; leaving Home or pausing starts over.
 * [isCalm] says whether nothing is over it.
 */
@Composable
internal fun ReviewWhenCalm(
    onHome: Boolean,
    isCalm: () -> Boolean,
    ask: suspend (isCalm: () -> Boolean) -> Unit,
) {
    val currentIsCalm by rememberUpdatedState(isCalm)
    val currentAsk by rememberUpdatedState(ask)
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow
        .collectAsState()
    val onScreen = onHome && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(onScreen) {
        if (!onScreen) return@LaunchedEffect
        delay(REVIEW_CALM_MILLIS)
        currentAsk { currentIsCalm() }
    }
}
