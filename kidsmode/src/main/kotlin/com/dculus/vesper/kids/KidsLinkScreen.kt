@file:Suppress("MagicNumber")

package com.dculus.vesper.kids

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.dculus.vesper.core.sync.LinkTokens
import com.dculus.vesper.core.ui.components.LoadingSpinner
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.PillButtonSize
import com.dculus.vesper.core.ui.components.PillButtonVariant
import com.dculus.vesper.core.ui.theme.V5Gradients
import com.dculus.vesper.core.ui.theme.V5Screen
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.dculus.vesper.core.ui.theme.grainOverlay
import com.dculus.vesper.core.ui.theme.v5NavigationBarPadding
import com.dculus.vesper.core.ui.theme.v5StatusBarPadding
import com.dculus.vesper.kidsmode.R
import timber.log.Timber

internal const val KIDS_LINK_LOADING_TAG = "kids_link_loading"
internal const val KIDS_LINK_SEND_TAG = "kids_link_send"

/** Kids: show code. Shows the one-time link code (QR and text) and moves on once the parent has claimed it. */
@Composable
fun KidsLinkRoute(
    onClaim: (token: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: KidsLinkViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val currentOnClaim by rememberUpdatedState(onClaim)
    LaunchedEffect(state) {
        (state as? KidsLinkState.Claimed)?.let { currentOnClaim(it.token) }
    }
    KidsLinkScreen(
        state = state,
        onRetry = viewModel::retry,
        modifier = modifier,
    )
}

@Composable
internal fun KidsLinkScreen(
    state: KidsLinkState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    V5Screen(darkContent = true, modifier = modifier, background = V5Gradients.kidsQr.adaptive) {
        Box(Modifier.fillMaxSize().grainOverlay())
        val colors = VesperTheme.colors
        val type = VesperTheme.type
        // The send button sits at the bottom when the screen fits and scrolls into reach when it does not.
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val minHeight = maxHeight
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = minHeight)
                    .v5StatusBarPadding(extra = 18.dp)
                    .v5NavigationBarPadding(extra = 36.dp)
                    .padding(horizontal = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stringResource(R.string.app_name),
                    style = type.label.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onGradient,
                )
                Text(
                    stringResource(R.string.kids_link_title),
                    style = type.headline.copy(lineHeight = 36.7.sp),
                    color = colors.onGradient,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 20.dp),
                )
                Text(
                    stringResource(R.string.kids_link_subtitle),
                    style = type.body.copy(fontWeight = FontWeight.Medium),
                    color = colors.onGradient,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp),
                )
                when (state) {
                    is KidsLinkState.Waiting -> {
                        WaitingCode(state)
                    }

                    KidsLinkState.Failed -> {
                        Text(
                            stringResource(R.string.kids_link_failed),
                            style = type.body.copy(fontWeight = FontWeight.Medium),
                            color = colors.onGradient,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 30.dp),
                        )
                        PillButton(
                            text = stringResource(R.string.kids_link_retry),
                            onClick = onRetry,
                            variant = PillButtonVariant.Glass,
                            size = PillButtonSize.Sheet,
                            modifier = Modifier.fillMaxWidth().padding(top = 22.dp),
                        )
                    }

                    // Publishing the code, or moving on to Consent once it was claimed.
                    KidsLinkState.Loading, is KidsLinkState.Claimed -> {
                        LoadingSpinner(
                            color = colors.onGradient,
                            modifier = Modifier.padding(top = 30.dp).testTag(KIDS_LINK_LOADING_TAG),
                        )
                    }
                }
            }
        }
    }
}

/** The QR, the same code in text, the countdown and the button that sends it to a parent who is elsewhere. */
@Composable
private fun ColumnScope.WaitingCode(state: KidsLinkState.Waiting) {
    val colors = VesperTheme.colors
    val type = VesperTheme.type
    val context = LocalContext.current
    val code = LinkTokens.formatLinkCode(state.token)
    val spelled = state.token.toList().joinToString(" ")
    val message = stringResource(R.string.kids_link_share_text, LinkTokens.webLink(state.token), code)
    QrCard(state.uri, Modifier.padding(top = 24.dp))
    Text(
        stringResource(R.string.kids_link_code_label),
        style = type.body.copy(fontWeight = FontWeight.SemiBold),
        color = colors.onGradient,
        modifier = Modifier.padding(top = 20.dp),
    )
    Text(
        code,
        style = type.headline.copy(fontSize = 38.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.08.em),
        color = colors.onGradient,
        textAlign = TextAlign.Center,
        // Read out character by character, not as a word.
        modifier = Modifier.padding(top = 4.dp).semantics { contentDescription = spelled },
    )
    Text(
        stringResource(R.string.kids_link_expires, state.remaining),
        style = type.body.copy(fontWeight = FontWeight.SemiBold),
        color = colors.onGradient,
        modifier = Modifier.padding(top = 4.dp),
    )
    Spacer(Modifier.weight(1f))
    PillButton(
        text = stringResource(R.string.kids_link_send),
        onClick = { context.shareText(message) },
        variant = PillButtonVariant.White,
        modifier = Modifier.fillMaxWidth().padding(top = 20.dp).testTag(KIDS_LINK_SEND_TAG),
    )
}

private fun Context.shareText(text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    try {
        startActivity(Intent.createChooser(send, null))
    } catch (e: ActivityNotFoundException) {
        Timber.w(e, "No app to send the link code with")
    }
}

/** Ink modules on a white r38 card (padding 18, 176 dp code); a stock camera app needs the contrast and quiet zone. */
@Composable
private fun QrCard(
    uri: String,
    modifier: Modifier = Modifier,
) {
    val colors = VesperTheme.colors
    val ink = colors.ink.toArgb()
    val light = Color.White.toArgb()
    val bitmap = remember(uri, ink, light) { QrCodes.bitmap(uri, ink, light) }
    val description = stringResource(R.string.kids_link_qr_description)
    val shape = VesperTheme.shapes.hero
    val shadow = colors.ink.copy(alpha = 0.5f)
    Box(
        modifier
            .shadow(30.dp, shape, ambientColor = shadow, spotColor = shadow)
            .background(colors.surface, shape)
            .padding(18.dp),
    ) {
        Image(
            bitmap = bitmap,
            contentDescription = description,
            filterQuality = FilterQuality.None,
            modifier = Modifier.size(176.dp),
        )
    }
}
