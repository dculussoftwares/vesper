package com.dculus.vesper.feature.devices

import androidx.compose.runtime.Composable
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable

/** Where the parent types the code the child sent. */
@Serializable
object LinkEnter

/** A link the parent opened: asked about before anything is claimed. [token] is already validated. */
@Serializable
data class LinkRequest(
    val token: String,
)

fun NavController.navigateToLinkEnter() = navigate(LinkEnter) { launchSingleTop = true }

fun NavController.navigateToLinkRequest(token: String) = navigate(LinkRequest(token))

/** Enter their code: [onCode] gets a well-formed link code. */
fun NavGraphBuilder.linkEnterScreen(
    onBack: () -> Unit,
    onCode: (token: String) -> Unit,
) {
    composable<LinkEnter> { LinkEnterScreen(onBack, onCode) }
}

/**
 * A link the parent opened. [onContinue] claims it on the confirm step; [onDismiss] is "Not now" and Back; [onSignIn]
 * when there is no account yet.
 */
fun NavGraphBuilder.linkRequestScreen(
    onDismiss: (token: String) -> Unit,
    onContinue: (token: String) -> Unit,
    onSignIn: () -> Unit,
    viewModelProvider: (@Composable () -> LinkAddViewModel)? = null,
) {
    composable<LinkRequest> { entry ->
        val token = entry.toRoute<LinkRequest>().token
        LinkRequestRoute(
            token,
            { onDismiss(token) },
            onContinue,
            onSignIn,
            viewModelProvider?.invoke() ?: hiltViewModel(),
        )
    }
}
