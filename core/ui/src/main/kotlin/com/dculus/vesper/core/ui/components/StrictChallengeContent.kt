@file:Suppress("MagicNumber")

package com.dculus.vesper.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.dculus.vesper.core.model.EmergencyState
import com.dculus.vesper.core.model.Strictness
import com.dculus.vesper.core.ui.R
import com.dculus.vesper.core.ui.theme.VesperTheme
import kotlinx.coroutines.delay
import java.text.Normalizer

const val STRICT_CONFIRM_TAG = "strict_confirm"
const val STRICT_CANCEL_TAG = "strict_cancel"
const val STRICT_EMERGENCY_TAG = "strict_emergency"
const val STRICT_INPUT_TAG = "strict_input"

internal const val STRICT_WAIT_SECONDS = 30

/** More new characters than a word or two in one edit is pasted text, not typing. */
private const val MAX_TYPED_AT_ONCE = 15

/** Seconds at which the countdown is read out again. */
private const val ANNOUNCE_STEP = 10

/** The typed sentence counts whatever its case and the spaces around it. */
fun matchesSentence(
    typed: String,
    sentence: String,
): Boolean = typed.comparable().equals(sentence.comparable(), ignoreCase = true)

/** Keyboards differ in how they compose accented letters and matras, so both sides are compared composed. */
private fun String.comparable(): String = Normalizer.normalize(trim(), Normalizer.Form.NFC)

/** False for an edit that drops a whole sentence in at once. */
internal fun isTyped(
    before: String,
    after: String,
): Boolean = after.length - before.length <= MAX_TYPED_AT_ONCE

/**
 * The body of the strict challenge sheet (put it inside a `V5BottomSheet`): a countdown, a sentence to type or "it
 * is locked", and always the emergency unlock. [onPass] is only called once the countdown or sentence is done.
 */
@Composable
fun ColumnScope.StrictChallengeContent(
    level: Strictness,
    emergency: EmergencyState,
    onPass: () -> Unit,
    onStartEmergency: () -> Unit,
    onUseEmergency: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        // Scrolls with large fonts and the keyboard open, so every button stays reachable.
        modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(VesperTheme.spacing.gap12),
    ) {
        when (level) {
            Strictness.LOCKED -> {
                StrictHeading(R.string.strict_locked_title, R.string.strict_locked_body)
            }

            Strictness.TYPE -> {
                TypeChallenge(onPass)
            }

            Strictness.WAIT, Strictness.OFF -> {
                WaitChallenge(onPass)
            }
        }
        PillButton(
            text = stringResource(R.string.strict_keep),
            onClick = onCancel,
            variant = PillButtonVariant.Secondary,
            modifier = Modifier.fillMaxWidth().testTag(STRICT_CANCEL_TAG),
        )
        Emergency(emergency, onStartEmergency, onUseEmergency)
    }
}

@Composable
private fun ColumnScope.StrictHeading(
    title: Int,
    body: Int,
) {
    Text(
        stringResource(title),
        style = VesperTheme.type.heading,
        color = VesperTheme.colors.ink,
        modifier = Modifier.semantics { heading() },
    )
    Text(stringResource(body), style = VesperTheme.type.body, color = VesperTheme.colors.textSecondary)
}

@Composable
private fun ColumnScope.WaitChallenge(onPass: () -> Unit) {
    var left by remember { mutableIntStateOf(STRICT_WAIT_SECONDS) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Leaving the screen cancels the count, and coming back starts it from the top.
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            left = STRICT_WAIT_SECONDS
            while (left > 0) {
                delay(1_000)
                left--
            }
        }
    }
    StrictHeading(R.string.strict_wait_title, R.string.strict_wait_body)
    // Read out at 30, 20 and 10 seconds and at the end, not every second.
    val spoken = (left + ANNOUNCE_STEP - 1) / ANNOUNCE_STEP * ANNOUNCE_STEP
    val announcement =
        if (spoken > 0) {
            pluralStringResource(R.plurals.strict_wait_seconds_left, spoken, spoken)
        } else {
            stringResource(R.string.strict_wait_done)
        }
    Text(
        left.toString(),
        style = VesperTheme.type.displayXL.copy(fontSize = 72.sp),
        color = VesperTheme.colors.ink,
        modifier =
            Modifier.clearAndSetSemantics {
                contentDescription = announcement
                liveRegion = LiveRegionMode.Polite
            },
    )
    PillButton(
        text = stringResource(R.string.strict_confirm),
        onClick = onPass,
        enabled = left == 0,
        modifier = Modifier.fillMaxWidth().testTag(STRICT_CONFIRM_TAG),
    )
}

/** No "Paste" in the field's menu. */
private object NoToolbar : TextToolbar {
    override val status: TextToolbarStatus = TextToolbarStatus.Hidden

    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?,
    ) = Unit

    override fun hide() = Unit
}

@Composable
private fun ColumnScope.TypeChallenge(onPass: () -> Unit) {
    val sentence = stringResource(R.string.strict_type_sentence)
    var typed by rememberSaveable { mutableStateOf("") }
    StrictHeading(R.string.strict_type_title, R.string.strict_type_body)
    Text(sentence, style = VesperTheme.type.bodyL, color = VesperTheme.colors.ink)
    CompositionLocalProvider(LocalTextToolbar provides NoToolbar) {
        V5TextField(
            value = typed,
            onValueChange = { if (isTyped(typed, it)) typed = it },
            placeholder = stringResource(R.string.strict_type_placeholder),
            keyboardOptions =
                KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, autoCorrectEnabled = false),
            modifier = Modifier.testTag(STRICT_INPUT_TAG),
        )
    }
    PillButton(
        text = stringResource(R.string.strict_confirm),
        onClick = onPass,
        enabled = matchesSentence(typed, sentence),
        modifier = Modifier.fillMaxWidth().testTag(STRICT_CONFIRM_TAG),
    )
}

@Composable
private fun ColumnScope.Emergency(
    state: EmergencyState,
    onStart: () -> Unit,
    onUse: () -> Unit,
) {
    val tag = Modifier.fillMaxWidth().testTag(STRICT_EMERGENCY_TAG)
    when (state) {
        EmergencyState.None -> {
            PillButton(
                text = stringResource(R.string.strict_emergency_start),
                onClick = onStart,
                variant = PillButtonVariant.Text,
                modifier = tag,
            )
        }

        is EmergencyState.Waiting -> {
            val seconds = ((state.remainingMs + 999) / 1_000).toInt()
            val minutes = (seconds + 59) / 60
            // Spoken and shown in whole minutes, so a screen reader is not interrupted every second.
            Text(
                pluralStringResource(R.plurals.strict_emergency_waiting, minutes, minutes),
                style = VesperTheme.type.body,
                color = VesperTheme.colors.textSecondary,
                modifier = tag.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        EmergencyState.Ready -> {
            Text(
                stringResource(R.string.strict_emergency_ready),
                style = VesperTheme.type.body,
                color = VesperTheme.colors.textSecondary,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            PillButton(text = stringResource(R.string.strict_emergency_use), onClick = onUse, modifier = tag)
        }
    }
}

@Preview(widthDp = 390)
@Composable
internal fun StrictWaitPreview() {
    V5PreviewSurface(gradient = false) {
        Column { StrictChallengeContent(Strictness.WAIT, EmergencyState.None, {}, {}, {}, {}) }
    }
}

@Preview(widthDp = 390)
@Composable
internal fun StrictTypePreview() {
    V5PreviewSurface(gradient = false) {
        Column {
            StrictChallengeContent(Strictness.TYPE, EmergencyState.Waiting(remainingMs = 240_000), {}, {}, {}, {})
        }
    }
}
