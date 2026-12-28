@file:Suppress("MagicNumber")

package com.dculus.vesper.feature.devices

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dculus.vesper.core.sync.LinkTokens
import com.dculus.vesper.core.ui.components.LoadingSpinner
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.PillButtonVariant
import com.dculus.vesper.core.ui.components.RoundIconButton
import com.dculus.vesper.core.ui.components.V5Card
import com.dculus.vesper.core.ui.icons.V5Icons
import com.dculus.vesper.core.ui.theme.V5Screen
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.dculus.vesper.core.ui.theme.v5NavigationBarPadding
import com.dculus.vesper.core.ui.theme.v5StatusBarPadding

internal const val LINK_REQUEST_CONTINUE_TAG = "link_request_continue"
internal const val LINK_REQUEST_DISMISS_TAG = "link_request_dismiss"
internal const val LINK_REQUEST_SIGN_IN_TAG = "link_request_sign_in"

@Composable
internal fun LinkRequestRoute(
    token: String,
    onDismiss: () -> Unit,
    onContinue: (String) -> Unit,
    onSignIn: () -> Unit,
    viewModel: LinkAddViewModel,
) {
    val state = viewModel.state.collectAsStateWithLifecycle().value
    BackHandler(onBack = onDismiss)
    LinkRequestScreen(state, token, onDismiss, { onContinue(token) }, onSignIn)
}

/**
 * "Link this phone?": anyone can send a link, so nothing is claimed until the parent says so. A signed-out parent
 * signs in first and comes back here.
 */
@Composable
internal fun LinkRequestScreen(
    state: LinkAddState,
    token: String,
    onDismiss: () -> Unit,
    onContinue: () -> Unit,
    onSignIn: () -> Unit,
) {
    V5Screen(darkContent = false) {
        val colors = VesperTheme.colors
        Column(
            Modifier
                .fillMaxSize()
                .v5StatusBarPadding(extra = 10.dp)
                .v5NavigationBarPadding(extra = 36.dp)
                .padding(horizontal = VesperTheme.spacing.screenOnboarding),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            RoundIconButton(
                icon = V5Icons.back,
                contentDescription = stringResource(R.string.link_back),
                onClick = onDismiss,
                modifier = Modifier.testTag(LINK_BACK_TAG),
            )
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                when (state) {
                    LinkAddState.Loading -> {
                        LoadingSpinner()
                    }

                    LinkAddState.SignedOut -> {
                        LinkTitle(stringResource(R.string.link_signin_title))
                        LinkBody(stringResource(R.string.link_request_signin_body))
                    }

                    LinkAddState.SignedIn -> {
                        LinkTitle(stringResource(R.string.link_request_title))
                        LinkBody(stringResource(R.string.link_request_body))
                        // An older Kids app's long token is not something to read out: only link codes are shown.
                        if (token.length == LinkTokens.LINK_CODE_LENGTH) {
                            V5Card(Modifier.fillMaxWidth(), radius = 34.dp, padding = 18.dp) {
                                Text(
                                    LinkTokens.formatLinkCode(token),
                                    style = VesperTheme.type.headline.copy(fontSize = 36.sp),
                                    color = colors.ink,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                                )
                            }
                        }
                    }
                }
            }
            when (state) {
                LinkAddState.Loading -> {
                    Unit
                }

                LinkAddState.SignedOut -> {
                    PillButton(
                        text = stringResource(R.string.link_signin_cta),
                        onClick = onSignIn,
                        modifier = Modifier.fillMaxWidth().testTag(LINK_REQUEST_SIGN_IN_TAG),
                    )
                }

                LinkAddState.SignedIn -> {
                    PillButton(
                        text = stringResource(R.string.link_request_continue),
                        onClick = onContinue,
                        modifier = Modifier.fillMaxWidth().testTag(LINK_REQUEST_CONTINUE_TAG),
                    )
                }
            }
            PillButton(
                text = stringResource(R.string.link_request_dismiss),
                onClick = onDismiss,
                variant = PillButtonVariant.Text,
                modifier = Modifier.fillMaxWidth().testTag(LINK_REQUEST_DISMISS_TAG),
            )
        }
    }
}
