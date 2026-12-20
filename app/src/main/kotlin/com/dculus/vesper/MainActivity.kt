package com.dculus.vesper

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navOptions
import com.dculus.vesper.analytics.ConsentScreen
import com.dculus.vesper.core.analytics.Analytics
import com.dculus.vesper.core.analytics.AnalyticsConsent
import com.dculus.vesper.core.analytics.AnalyticsEvents
import com.dculus.vesper.core.blocking.standard.StandardEngineStarter
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.dculus.vesper.core.update.InAppUpdateController
import com.dculus.vesper.core.update.UpdatePrompt
import com.dculus.vesper.feature.account.navigateToAccount
import com.dculus.vesper.kids.monitoring.MonitoringLauncher
import com.dculus.vesper.navigation.AppStartViewModel
import com.dculus.vesper.navigation.StartGraph
import com.dculus.vesper.navigation.VesperNavigation
import com.dculus.vesper.navigation.asksForHealth
import com.dculus.vesper.navigation.deviceToOpen
import com.dculus.vesper.navigation.healthRequestOnCreate
import com.dculus.vesper.navigation.openRemoteDevice
import com.dculus.vesper.navigation.shouldOpenHealth
import com.dculus.vesper.role.AppRole
import com.dculus.vesper.role.RolePickerScreen
import com.dculus.vesper.role.RoleViewModel
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val appStart: AppStartViewModel by viewModels()
    private val roleViewModel: RoleViewModel by viewModels()

    @Inject lateinit var monitoringLauncher: MonitoringLauncher

    @Inject lateinit var standardEngine: StandardEngineStarter

    @Inject lateinit var analytics: Analytics

    // Created in onCreate: a field initializer would run before the activity has a context.
    private lateinit var updates: InAppUpdateController

    /** Set by the watchdog notice (and a new intent): open Profile, where the permission health list is. */
    private var openHealth by mutableStateOf(false)

    /** Set by a tapped push: the linked phone whose screen to open. */
    private var openDevice by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition {
            // A child's phone has no parent start graph: the Kids screens start themselves.
            (appStart.startGraph.value == null && roleViewModel.role.value != AppRole.CHILD) ||
                appStart.consent.value == null
        }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        updates = InAppUpdateController(this)
        openHealth = healthRequestOnCreate(intent, savedInstanceState != null)
        // A recreated activity still holds the original intent, and must not navigate again: only a phone that was
        // not opened yet (consent or start-up still in the way) is carried over.
        openDevice =
            if (savedInstanceState == null) intent.deviceToOpen() else savedInstanceState.getString(STATE_OPEN_DEVICE)
        setContent {
            VesperTheme {
                val consent = appStart.consent.collectAsState().value
                val startGraph = appStart.startGraph.collectAsState().value
                val role = roleViewModel.role.collectAsState().value
                // An install from before the choice existed was always a parent's.
                LaunchedEffect(role, startGraph) {
                    if (role == null && startGraph == StartGraph.MAIN) roleViewModel.confirmParent()
                }
                when {
                    role == AppRole.CHILD -> {
                        ChildPhone(updates, onUseAsParentPhone = roleViewModel::useAsParentPhone)
                    }

                    consent == null || startGraph == null -> {
                        Unit
                    }

                    // Fresh install: whose phone is this, before anything else (stats are never asked of a child).
                    role == null && startGraph == StartGraph.ONBOARDING -> {
                        RolePickerScreen(
                            onMine = roleViewModel::confirmParent,
                            onChild = roleViewModel::useAsChildPhone,
                        )
                    }

                    consent == AnalyticsConsent.UNDECIDED -> {
                        ConsentScreen(onShare = appStart::shareStats, onDecline = appStart::declineStats)
                    }

                    else -> {
                        ParentApp(startGraph)
                    }
                }
            }
        }
    }

    @Composable
    private fun ParentApp(startGraph: StartGraph) {
        val navController = rememberNavController()
        LaunchedEffect(openHealth, startGraph) {
            // Only once onboarding is done: before that the system check is the start screen.
            if (shouldOpenHealth(openHealth, startGraph)) {
                openHealth = false
                navController.navigateToAccount(navOptions { launchSingleTop = true })
            }
        }
        LaunchedEffect(openDevice, startGraph) {
            val id = openDevice
            if (id != null && startGraph == StartGraph.MAIN) {
                openDevice = null
                navController.openRemoteDevice(id)
            }
        }
        VesperNavigation(
            navController = navController,
            startGraph = startGraph,
            onFinishOnboarding = appStart::completeOnboarding,
            onUseAsChildPhone = roleViewModel::useAsChildPhone,
            onScreen = {
                analytics.track(
                    AnalyticsEvents.SCREEN_VIEW,
                    mapOf(AnalyticsEvents.Props.SCREEN to it),
                )
            },
        )
        UpdatePrompt(updates)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_OPEN_DEVICE, openDevice)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // singleTop in the manifest: a notice tapped while the app runs lands here instead of just coming forward.
        if (intent.asksForHealth()) openHealth = true
        intent.deviceToOpen()?.let { openDevice = it }
    }

    override fun onStart() {
        super.onStart()
        // Child phone: a foreground start is always allowed here; no-op while nothing is linked.
        monitoringLauncher.sync()
    }

    override fun onResume() {
        super.onResume()
        // Back from a Settings screen: a permission may just have been granted or revoked.
        standardEngine.sync()
    }

    private companion object {
        const val STATE_OPEN_DEVICE = "open_device"
    }
}
