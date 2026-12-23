@file:Suppress("MagicNumber")

package com.dculus.vesper.core.blocking.screen

import android.os.PowerManager
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.dculus.vesper.core.blocking.R
import com.dculus.vesper.core.model.DEFAULT_PAUSE_SECONDS
import com.dculus.vesper.core.ui.components.AppIconTile
import com.dculus.vesper.core.ui.components.Numeral
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.PillButtonVariant
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.dculus.vesper.core.ui.theme.rememberInfiniteMotion
import kotlinx.coroutines.delay

private const val SECOND_MS = 1000L
private const val BREATH_MS = 4000
private const val BREATH_SCALE = 1.18f

/**
 * The countdown of a "pause before opening" screen. It starts over whenever the screen goes to the background or is
 * switched off (the overlay window has no lifecycle of its own that says so, hence the second check).
 */
@Composable
internal fun PauseHost(
    request: BlockRequest,
    onDontOpen: () -> Unit,
    onOpen: () -> Unit,
) {
    val total = request.decision.pauseSecs ?: DEFAULT_PAUSE_SECONDS
    var left by remember(request) { mutableIntStateOf(total) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    LaunchedEffect(request, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            left = total
            while (true) {
                delay(SECOND_MS)
                left =
                    when {
                        power?.isInteractive == false -> total
                        left > 0 -> left - 1
                        else -> 0
                    }
            }
        }
    }
    PauseScreen(
        pkg = request.pkg,
        appLabel = request.appLabel,
        totalSecs = total,
        secondsLeft = left,
        onDontOpen = onDontOpen,
        onOpen = onOpen,
    )
}

/**
 * "Take a breath" with a countdown, then the question and the two choices. Same layout and art as [BlockScreen].
 * TalkBack hears the start and the end of the countdown, not every second.
 */
@Composable
fun PauseScreen(
    pkg: String,
    appLabel: String?,
    totalSecs: Int,
    secondsLeft: Int,
    onDontOpen: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val name = appLabel?.takeIf { it.isNotBlank() } ?: pkg.substringAfterLast('.')
    val done = secondsLeft <= 0
    BlockScaffold(
        modifier = modifier,
        top = {
            val colors = VesperTheme.colors
            val type = VesperTheme.type
            // Stands still when animations are removed on the phone.
            val breath by rememberInfiniteMotion(
                from = 1f,
                to = BREATH_SCALE,
                durationMillis = BREATH_MS,
                easing = FastOutSlowInEasing,
                repeatMode = RepeatMode.Reverse,
            )
            AppIconTile(
                pkg = pkg,
                size = 76.dp,
                label = appLabel,
                modifier =
                    Modifier
                        .padding(8.dp)
                        .scale(if (done) 1f else breath)
                        .shadow(16.dp, RoundedCornerShape(26.dp), clip = false, spotColor = colors.ink),
            )
            Text(
                text =
                    if (done) stringResource(R.string.pause_question, name) else stringResource(R.string.pause_title),
                style = type.headline,
                color = colors.onGradient,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 14.dp),
            )
            if (!done) {
                Numeral(
                    text = secondsLeft.toString(),
                    contentDescription = secondsLeft.toString(),
                    fontSize = 81.sp,
                    color = colors.onGradient,
                    modifier = Modifier.padding(top = 22.dp).clearAndSetSemantics {},
                )
            }
            CountdownAnnouncement(totalSecs, done)
        },
        bottom = {
            if (done) {
                PillButton(
                    text = stringResource(R.string.pause_dont_open),
                    onClick = onDontOpen,
                    variant = PillButtonVariant.White,
                    modifier = Modifier.fillMaxWidth(),
                )
                PillButton(
                    text = stringResource(R.string.pause_open, name),
                    onClick = onOpen,
                    variant = PillButtonVariant.Text,
                    textColor = VesperTheme.colors.onGradient,
                    modifier = Modifier.padding(top = 4.dp).fillMaxWidth(),
                )
            }
        },
    )
}

/** An invisible live region: its text changes twice, when the countdown starts and when it ends. */
@Composable
private fun CountdownAnnouncement(
    totalSecs: Int,
    done: Boolean,
) {
    // Set after the first frame: a live region that appears with its text already in it is not announced.
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { ready = true }
    val text =
        when {
            !ready -> ""
            done -> stringResource(R.string.pause_countdown_done)
            else -> pluralStringResource(R.plurals.pause_countdown_started, totalSecs, totalSecs)
        }
    Box(
        Modifier.size(1.dp).semantics {
            contentDescription = text
            liveRegion = LiveRegionMode.Polite
        },
    )
}

@Preview(widthDp = 360, heightDp = 720)
@Composable
internal fun PauseScreenCountingPreview() {
    PauseScreen("com.instagram.android", "Instagram", 10, 7, onDontOpen = {}, onOpen = {})
}

@Preview(widthDp = 360, heightDp = 720)
@Composable
internal fun PauseScreenDonePreview() {
    PauseScreen("com.instagram.android", "Instagram", 10, 0, onDontOpen = {}, onOpen = {})
}
