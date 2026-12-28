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
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navOptions
import com.dculus.vesper.analytics.ConsentScreen
import com.dculus.vesper.core.analytics.Analytics
import com.dculus.vesper.core.analytics.AnalyticsConsent
import com.dculus.vesper.core.analytics.AnalyticsEvents
import com.dculus.vesper.core.blocking.standard.StandardEngineStarter
import com.dculus.vesper.core.data.repository.BreakRepository
import com.dculus.vesper.core.navigation.Home
import com.dculus.vesper.core.navigation.MainGraph
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.dculus.vesper.core.update.InAppUpdateController
import com.dculus.vesper.core.update.UpdateGate
import com.dculus.vesper.core.update.UpdatePrompt
import com.dculus.vesper.core.update.UpdateUi
import com.dculus.vesper.feature.account.navigateToAccount
import com.dculus.vesper.feature.insights.InsightsRequests
import com.dculus.vesper.navigation.AppStartViewModel
import com.dculus.vesper.navigation.MainTab
import com.dculus.vesper.navigation.PairingLinks
import com.dculus.vesper.navigation.StartGraph
import com.dculus.vesper.navigation.VesperNavigation
import com.dculus.vesper.navigation.asksForHealth
import com.dculus.vesper.navigation.asksForInsights
import com.dculus.vesper.navigation.deviceToOpen
import com.dculus.vesper.navigation.healthRequestOnCreate
import com.dculus.vesper.navigation.navigateToTab
import com.dculus.vesper.navigation.openLinkRequest
import com.dculus.vesper.navigation.openRemoteDevice
import com.dculus.vesper.navigation.shouldOpenHealth
import com.dculus.vesper.navigation.showBreak
import com.dculus.vesper.navigation.takeBreakSource
import com.dculus.vesper.review.ReviewPrompter
import com.dculus.vesper.review.ReviewWhenCalm
import com.dculus.vesper.widget.WidgetUpdater
import com.dculus.vesper.widget.runningBreakEnd
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import java.time.Clock
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val appStart: AppStartViewModel by viewModels()

    @Inject lateinit var standardEngine: StandardEngineStarter

    @Inject lateinit var analytics: Analytics

    @Inject lateinit var insightsRequests: InsightsRequests

    @Inject lateinit var widgetUpdater: WidgetUpdater

    @Inject lateinit var breaks: BreakRepository

    @Inject lateinit var clock: Clock

    @Inject lateinit var reviews: ReviewPrompter

    // Created in onCreate: a field initializer would run before the activity has a context.
    private lateinit var updates: InAppUpdateController

    /** Set by the watchdog notice (and a new intent): open Profile, where the permission health list is. */
    private var openHealth by mutableStateOf(false)

    /** Set by the weekly summary notification: open Insights on the week. */
    private var openInsights by mutableStateOf(false)

    /** Set by a tapped push: the linked phone whose screen to open. */
    private var openDevice by mutableStateOf<String?>(null)

    /** Set by the widget or the Quick Settings tile: show the "Take a break" sheet. */
    private var openBreak by mutableStateOf(false)

    private val links = PairingLinks()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition {
            appStart.startGraph.value == null || appStart.consent.value == null
        }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        updates = InAppUpdateController(this)
        restore(savedInstanceState)
        setContent {
            VesperTheme {
                UpdateGate(updates) {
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
                                if (shouldOpenHealth(openHealth, startGraph)) {
                                    openHealth = false
                                    navController.navigateToAccount(navOptions { launchSingleTop = true })
                                }
                            }
                            WeeklySummaryLink(navController, startGraph)
                            LaunchedEffect(openDevice, startGraph) {
                                val id = openDevice
                                if (id != null && startGraph == StartGraph.MAIN) {
                                    openDevice = null
                                    navController.openRemoteDevice(id)
                                }
                            }
                            ShowBreakWhenAsked(navController, startGraph)
                            AskAboutLink(navController, startGraph)
                            VesperNavigation(
                                navController = navController,
                                startGraph = startGraph,
                                onFinishOnboarding = appStart::completeOnboarding,
                                takeLink = links::open,
                                onLinkAnswer = links::answered,
                                onScreen = {
                                    analytics.track(
                                        AnalyticsEvents.SCREEN_VIEW,
                                        mapOf(AnalyticsEvents.Props.SCREEN to it),
                                    )
                                },
                            )
                            Prompts(navController)
                        }
                    }
                }
            }
        }
    }

    /** What the launch (or a recreated activity) still has to open. */
    private fun restore(savedInstanceState: Bundle?) {
        openHealth = healthRequestOnCreate(intent, savedInstanceState != null)
        openInsights = savedInstanceState == null && intent.asksForInsights()
        // A recreated activity still holds the original intent, and must not navigate again: only a phone that was
        // not opened yet (consent or start-up still in the way) is carried over.
        openDevice =
            if (savedInstanceState == null) intent.deviceToOpen() else savedInstanceState.getString(STATE_OPEN_DEVICE)
        openBreak = savedInstanceState?.getBoolean(STATE_OPEN_BREAK) == true
        links.restore(intent, savedInstanceState)
        if (savedInstanceState == null) takeBreakTap(intent)
    }

    /** Follows a tap on the weekly summary notification, once onboarding is done. */
    @Composable
    private fun WeeklySummaryLink(
        navController: NavController,
        startGraph: StartGraph,
    ) {
        LaunchedEffect(openInsights, startGraph) {
            if (openInsights && startGraph == StartGraph.MAIN) {
                openInsights = false
                insightsRequests.openWeek()
                navController.navigateToTab(MainTab.INSIGHTS)
            }
        }
    }

    /**
     * An opened pairing link, once the main app is up. Before that it waits: finishing onboarding shows it (see
     * [VesperNavigation]). The start graph does not change after onboarding, so the screen on top counts too.
     */
    @Composable
    private fun AskAboutLink(
        navController: NavController,
        startGraph: StartGraph,
    ) {
        val destination = navController.currentBackStackEntryAsState().value?.destination
        val inMain = startGraph == StartGraph.MAIN || destination?.hierarchy?.any { it.hasRoute<MainGraph>() } == true
        LaunchedEffect(links.toOpen, inMain) {
            if (links.toOpen != null && inMain) links.open()?.let(navController::openLinkRequest)
        }
    }

    /**
     * The update sheet, and the Play rating card when one is due: only while Home is on screen with nothing over it.
     */
    @Composable
    private fun Prompts(navController: NavController) {
        UpdatePrompt(updates)
        val destination = navController.currentBackStackEntryAsState().value?.destination
        ReviewWhenCalm(
            onHome = destination?.hasRoute<Home>() == true,
            isCalm = {
                // Every sheet is its own dialog window, so it (like a system dialog) takes the focus from this one.
                hasWindowFocus() &&
                    navController.currentDestination?.hasRoute<Home>() == true &&
                    updates.ui.value == UpdateUi.NONE &&
                    !openBreak && !openHealth && !openInsights && openDevice == null && links.pending == null
            },
            ask = { isCalm -> reviews.askIfDue(this, isCalm) },
        )
    }

    /** A widget or tile tap, once the main app is up: Home with the "Take a break" sheet. */
    @Composable
    private fun ShowBreakWhenAsked(
        navController: NavController,
        startGraph: StartGraph,
    ) {
        LaunchedEffect(openBreak, startGraph) {
            if (openBreak && startGraph == StartGraph.MAIN) {
                // Never over a running break: starting one there would replace (and could shorten) it.
                val running = runningBreakEnd(breaks.observe().first(), clock.instant()) != null
                openBreak = false
                navController.showBreak(sheet = !running)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_OPEN_DEVICE, openDevice)
        outState.putBoolean(STATE_OPEN_BREAK, openBreak)
        links.save(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // singleTop in the manifest: a notice tapped while the app runs lands here instead of just coming forward.
        if (intent.asksForHealth()) openHealth = true
        if (intent.asksForInsights()) openInsights = true
        intent.deviceToOpen()?.let { openDevice = it }
        takeBreakTap(intent)
        links.onIntent(intent)
    }

    override fun onStop() {
        super.onStop()
        // Leaving for the home screen: what was just used or granted should be on the widget.
        widgetUpdater.requestRefresh()
    }

    private fun takeBreakTap(intent: Intent) {
        val source = intent.takeBreakSource() ?: return
        openBreak = true
        analytics.track(source.event)
    }

    override fun onResume() {
        super.onResume()
        // Back from a Settings screen: a permission may just have been granted or revoked.
        standardEngine.sync()
    }

    private companion object {
        const val STATE_OPEN_DEVICE = "open_device"
        const val STATE_OPEN_BREAK = "open_break"
    }
}
