package com.dculus.vesper.core.navigation

import kotlinx.serialization.Serializable

/*
 * Type-safe navigation routes. Feature modules never import each other, so the route objects live here and
 * every feature exposes its own `NavGraphBuilder.xxxScreen(...)` / `NavController.navigateToXxx()` pair.
 * Arguments are plain strings or null so every route can later be reached from a deep link.
 */

/** Nested graph: Welcome, SignIn, Permissions. */
@Serializable
data object OnboardingGraph

@Serializable
data object Welcome

/** [createAccount]: open in create-account mode (first run); the Account and link entry points open to sign in. */
@Serializable
data class SignIn(
    val createAccount: Boolean = false,
)

@Serializable
data object Permissions

/** The permissions screen on top of the main graph, for someone who is past onboarding and cannot block yet. */
@Serializable
data object PermissionSetup

/** Nested graph: the four tabs and every sub-screen. */
@Serializable
data object MainGraph

@Serializable
data object Home

@Serializable
data object Block

@Serializable
data object Devices

@Serializable
data object Insights

@Serializable
data object Account

/**
 * Block wizard. [target] is the child device id the block is for (null = this phone);
 * [prefill] is an optional template to start from (null = empty).
 */
@Serializable
data class BlockWizard(
    val target: String? = null,
    val prefill: String? = null,
    /** Edit mode: the id of the block to edit; the wizard opens at step 3 with its values. */
    val blockId: String? = null,
)

@Serializable
data object LinkAdd

@Serializable
data object LinkScan

@Serializable
data class LinkConfirm(
    val token: String,
)

@Serializable
data class RemoteDevice(
    val deviceId: String,
)

// Vesper Kids: Permissions (first run only), then Link (QR) → Consent → Home.

@Serializable
data object KidsPermissions

@Serializable
data object KidsLink

@Serializable
data class KidsConsent(
    val token: String,
)

@Serializable
data object KidsHome
