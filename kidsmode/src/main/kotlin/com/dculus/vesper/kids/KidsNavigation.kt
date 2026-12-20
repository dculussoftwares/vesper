package com.dculus.vesper.kids

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navOptions
import com.dculus.vesper.core.blocking.permissions.OemAutostart
import com.dculus.vesper.core.blocking.permissions.PermissionIntents
import com.dculus.vesper.core.navigation.KidsConsent
import com.dculus.vesper.core.navigation.KidsHome
import com.dculus.vesper.core.navigation.KidsLink
import com.dculus.vesper.core.navigation.KidsPermissions
import com.dculus.vesper.core.ui.components.BatteryGuidanceSheet
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.PillButtonSize
import com.dculus.vesper.core.ui.components.PillButtonVariant
import com.dculus.vesper.core.ui.components.ToastController
import com.dculus.vesper.core.ui.components.V5ToastHost
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.dculus.vesper.core.ui.theme.v5ScreenEnter
import com.dculus.vesper.core.ui.theme.v5ScreenExit
import com.dculus.vesper.feature.onboarding.PermissionsCopy
import com.dculus.vesper.feature.onboarding.PermissionsRoute
import com.dculus.vesper.feature.onboarding.PermissionsViewModel
import com.dculus.vesper.kidsmode.R
import kotlinx.coroutines.launch
import timber.log.Timber
import com.dculus.vesper.feature.onboarding.R as OnboardingR

/**
 * The Kids app UI: Permissions (first run) → Link (QR) → Consent → Home. Unlinking (or being unlinked) returns to Link.
 * [onUseAsParentPhone] (the phone app only) adds "use as a parent's phone" to the Link screen, where nothing is linked.
 * Home opens Permissions again while nothing can block, and comes back to Home after it.
 */
internal const val KIDS_BATTERY_GUIDANCE_TAG = "kids_battery_guidance"
internal const val KIDS_KEEP_RUNNING_TAG = "kids_keep_running"

@Composable
fun KidsNavigation(
    startRoute: Any,
    modifier: Modifier = Modifier,
    onSetupComplete: suspend () -> Unit = {},
    navController: NavHostController = rememberNavController(),
    permissionsViewModel: (@Composable () -> PermissionsViewModel)? = null,
    onUseAsParentPhone: (() -> Unit)? = null,
) {
    val density = LocalDensity.current
    val enter = remember(density) { v5ScreenEnter(density) }
    val exit = remember { v5ScreenExit() }
    val resources = LocalResources.current
    val toastScope = rememberCoroutineScope()
    val toast = remember { ToastController(toastScope) }
    // Every Kids screen is v5 and draws edge to edge.
    Box(modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = startRoute,
            enterTransition = { enter },
            exitTransition = { exit },
            popEnterTransition = { enter },
            popExitTransition = { exit },
        ) {
            composable<KidsPermissions> {
                val scope = rememberCoroutineScope()
                KidsPermissionsRoute(
                    onFinish = { incomplete ->
                        scope.launch {
                            // Setup only counts as done with the required three on, so the next launch asks again
                            // otherwise. The flag is stored before leaving, so a restart cannot show this again.
                            if (!incomplete) onSetupComplete()
                            if (navController.previousBackStackEntry != null) {
                                // Opened from Home ("Blocking is off"): back to Home, the phone is still linked.
                                navController.popBackStack()
                            } else {
                                navController.navigate(
                                    KidsLink,
                                    navOptions { popUpTo<KidsPermissions> { inclusive = true } },
                                )
                            }
                        }
                    },
                    viewModel = permissionsViewModel,
                )
            }
            composable<KidsLink> {
                KidsLinkRoute(
                    onUseAsParentPhone = onUseAsParentPhone,
                    onClaim = { token ->
                        navController.navigate(
                            KidsConsent(token),
                            navOptions { popUpTo<KidsLink> { inclusive = true } },
                        )
                    },
                )
            }
            composable<KidsConsent> {
                KidsConsentRoute(
                    onLink = { parent ->
                        toast.show(resources.getString(R.string.kids_linked_toast, parent))
                        navController.navigate(KidsHome, navOptions { popUpTo<KidsConsent> { inclusive = true } })
                    },
                    // Declined, or the code ran out: a fresh QR code, with no Consent screen left underneath.
                    onShowNewCode = {
                        navController.navigate(KidsLink, navOptions { popUpTo<KidsConsent> { inclusive = true } })
                    },
                )
            }
            composable<KidsHome> {
                KidsHomeRoute(
                    onDone = { outcome, parent ->
                        // Unlinking by the child says so; a parent-side unlink just returns to the Link screen.
                        if (outcome == HomeOutcome.Unlinked) {
                            toast.show(resources.getString(R.string.kids_unlinked_toast, parent))
                        }
                        navController.navigate(KidsLink, navOptions { popUpTo<KidsHome> { inclusive = true } })
                    },
                    onTurnOnBlocking = { navController.navigate(KidsPermissions) { launchSingleTop = true } },
                )
            }
        }
        V5ToastHost(toast, bottomOffset = 24.dp)
    }
}

/** The shared system check with Kids words and the battery guidance (strongly recommended on a child's phone). */
@Composable
private fun KidsPermissionsRoute(
    onFinish: (incomplete: Boolean) -> Unit,
    viewModel: (@Composable () -> PermissionsViewModel)?,
) {
    val context = LocalContext.current
    val copy =
        remember {
            PermissionsCopy(
                accessibilityWhy = OnboardingR.string.perms_accessibility_why_kids,
                body = R.string.kids_perms_body,
                disclosureTitle = R.string.kids_perms_disclosure_title,
                disclosureReads = R.string.kids_perms_disclosure_reads,
                disclosureWhy = R.string.kids_perms_disclosure_why,
                disclosureNever = R.string.kids_perms_disclosure_never,
            )
        }
    val appName = stringResource(R.string.app_name)
    val footer: @Composable () -> Unit = {
        var batteryVisible by rememberSaveable { mutableStateOf(false) }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(R.string.kids_battery_strong),
                style = VesperTheme.type.label,
                color = VesperTheme.colors.ink,
            )
            PillButton(
                text = stringResource(com.dculus.vesper.core.ui.R.string.sf_battery_title, appName),
                onClick = { batteryVisible = true },
                variant = PillButtonVariant.White,
                size = PillButtonSize.Medium,
                modifier = Modifier.testTag(KIDS_BATTERY_GUIDANCE_TAG),
            )
            if (OemAutostart.appliesTo(Build.MANUFACTURER)) {
                PillButton(
                    text = stringResource(R.string.kids_home_keep_running_title),
                    onClick = { OemAutostart.openOrAppInfo(context, Build.MANUFACTURER) },
                    variant = PillButtonVariant.White,
                    size = PillButtonSize.Medium,
                    modifier = Modifier.testTag(KIDS_KEEP_RUNNING_TAG),
                )
            }
            BatteryGuidanceSheet(
                visible = batteryVisible,
                onDismiss = { batteryVisible = false },
                onOpenBatterySettings = { context.openSafely(PermissionIntents.batteryOptimizationSettings()) },
                onOpenGuide = { url -> context.openSafely(Intent(Intent.ACTION_VIEW, Uri.parse(url))) },
                appName = appName,
            )
        }
    }
    // PermissionsRoute reports "not all required" with a message for the phone app's Account screen; Kids has none.
    if (viewModel != null) {
        PermissionsRoute(onFinish = { _, allGranted ->
            onFinish(!allGranted)
        }, copy = copy, footer = footer, viewModel = viewModel())
    } else {
        PermissionsRoute(onFinish = { _, allGranted -> onFinish(!allGranted) }, copy = copy, footer = footer)
    }
}
