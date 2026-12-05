package com.dculus.vesper

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.navigation.compose.rememberNavController
import com.dculus.vesper.analytics.ConsentScreen
import com.dculus.vesper.core.analytics.Analytics
import com.dculus.vesper.core.analytics.AnalyticsConsent
import com.dculus.vesper.core.analytics.AnalyticsEvents
import com.dculus.vesper.core.blocking.standard.StandardEngineStarter
import com.dculus.vesper.core.blocking.watchdog.AndroidWatchdogNotifier
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.dculus.vesper.feature.account.navigateToAccount
import com.dculus.vesper.navigation.AppStartViewModel
import com.dculus.vesper.navigation.StartGraph
import com.dculus.vesper.navigation.VesperNavigation
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val appStart: AppStartViewModel by viewModels()

    @Inject lateinit var standardEngine: StandardEngineStarter

    @Inject lateinit var analytics: Analytics

    /** Set by the watchdog notice (and a new intent): open Profile, where the permission health list is. */
    private var openHealth by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition {
            appStart.startGraph.value == null || appStart.consent.value == null
        }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        openHealth = intent?.getBooleanExtra(AndroidWatchdogNotifier.EXTRA_OPEN_HEALTH, false) == true
        setContent {
            VesperTheme {
                val consent = appStart.consent.collectAsState().value
                val startGraph = appStart.startGraph.collectAsState().value
                when {
                    consent == null || startGraph == null -> {
                        Unit
                    }

                    consent == AnalyticsConsent.UNDECIDED -> {
                        ConsentScreen(onShare = appStart::shareStats, onDecline = appStart::declineStats)
                    }

                    else -> {
                        val navController = rememberNavController()
                        LaunchedEffect(openHealth, startGraph) {
                            // Only once onboarding is done: before that the system check is the start screen.
                            if (openHealth && startGraph == StartGraph.MAIN) {
                                openHealth = false
                                navController.navigateToAccount()
                            }
                        }
                        VesperNavigation(
                            navController = navController,
                            startGraph = startGraph,
                            onFinishOnboarding = appStart::completeOnboarding,
                            onScreen = {
                                analytics.track(
                                    AnalyticsEvents.SCREEN_VIEW,
                                    mapOf(AnalyticsEvents.Props.SCREEN to it),
                                )
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(AndroidWatchdogNotifier.EXTRA_OPEN_HEALTH, false)) openHealth = true
    }

    override fun onResume() {
        super.onResume()
        // Back from a Settings screen: a permission may just have been granted or revoked.
        standardEngine.sync()
    }
}
