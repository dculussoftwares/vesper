package com.dculus.vesper.feature.devices

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.dculus.vesper.core.model.TamperKind
import com.dculus.vesper.core.sync.KidsRule
import com.dculus.vesper.core.sync.KidsRuleType
import com.dculus.vesper.core.sync.RemoteBlock
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.time.LocalTime
import java.util.TimeZone
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h1600dp-xxhdpi")
class RemoteDeviceScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val now = Instant.parse("2026-10-17T10:00:00Z")
    private val originalZone = TimeZone.getDefault()

    // The hero's "now" dot sits on the local hour, so pin the zone to match CI's.
    @Before
    fun pinUtc() = TimeZone.setDefault(TimeZone.getTimeZone("UTC"))

    @After
    fun restoreZone() = TimeZone.setDefault(originalZone)

    private val apps =
        listOf(
            RemoteAppRow("a.yt", "YouTube", 80, 1f, locked = false),
            RemoteAppRow("a.ig", "Instagram", 40, 0.5f, locked = true),
            RemoteAppRow("a.wa", "WhatsApp", 0, 0f, locked = false),
        )

    private val blocks =
        listOf(
            RemoteBlock(KidsRule("b1", "Instagram", KidsRuleType.Limit, limitMins = 30), enabled = true),
            RemoteBlock(
                KidsRule("b2", "School night", KidsRuleType.Schedule, start = "22:00", end = "07:00"),
                enabled = false,
            ),
        )

    private fun ready(
        online: Boolean = true,
        focusEndsAt: Instant? = null,
        alerts: List<RemoteAlertCard> = emptyList(),
        requests: List<RemoteRequestCard> = emptyList(),
        blocks: List<RemoteBlock> = this.blocks,
        apps: List<RemoteAppRow> = this.apps,
    ) = RemoteUiState.Ready(
        device =
            device(online = online).copy(
                model = "Pixel 7a",
                hourlyMins = List(24) { if (it in 15..21) 20 else 0 },
                focusEndsAt = focusEndsAt,
                lastSeen = now.minusSeconds(3 * 3600L),
            ),
        alerts = alerts,
        requests = requests,
        blocks = blocks,
        apps = apps,
        todayMins = 147,
    )

    private fun show(
        state: RemoteUiState,
        actions: RemoteActions = RemoteActions(),
    ) = composeRule.setContent {
        CompositionLocalProvider(LocalInspectionMode provides true) {
            Box(Modifier.width(360.dp).height(1600.dp)) {
                RemoteDeviceScreen(state, { now }, actions)
            }
        }
    }

    private val accessibilityAlert =
        RemoteAlertCard("a1", TamperKind.PERMISSION_LOST, "accessibility", LocalTime.of(10, 42), agoMins = 4)
    private val askForMore = RemoteRequestCard("r1", "Instagram", 15, 2)

    @Test
    fun onlineHeaderShowsBatteryAppAndTodaysTotal() {
        show(ready())
        composeRule.onNodeWithText("Aarav's phone").assertIsDisplayed()
        composeRule.onNodeWithText("Pixel 7a · 64% battery").assertIsDisplayed()
        composeRule.onNodeWithText("Online").assertIsDisplayed()
        composeRule.onNodeWithText("Screen time today").assertIsDisplayed()
        composeRule.onNodeWithText("Using YouTube now").assertIsDisplayed()
        composeRule.onNodeWithText("Controls").assertIsDisplayed()
        composeRule.onNodeWithText("Change what Aarav's phone can do right now").assertIsDisplayed()
        composeRule.onNodeWithText("Blocks").assertIsDisplayed()
        composeRule.onNodeWithText("Limits and schedules that repeat on their own").assertIsDisplayed()
        composeRule.onNodeWithText("Apps today").assertIsDisplayed()
        composeRule.onNodeWithText("Needs your attention").assertDoesNotExist()
        composeRule.onNodeWithText("New block").assertIsDisplayed()
        composeRule.onRoot().captureRoboImage("src/test/screenshots/RemoteOnline.png")
    }

    @Test
    fun emptyCardsShowBeforeTheFirstSyncAndKeepTheControls() {
        show(ready(blocks = emptyList(), apps = emptyList()))
        composeRule.onNodeWithTag(REMOTE_BLOCKS_EMPTY_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("No blocks yet").assertIsDisplayed()
        composeRule.onNodeWithText("Tap New block to start one for this phone.").assertIsDisplayed()
        composeRule.onNodeWithTag(REMOTE_APPS_EMPTY_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("Waiting for Aarav's phone's first sync").assertIsDisplayed()
        composeRule
            .onNodeWithText(
                "Apps and screen time show up here once Vesper Kids on that phone goes online.",
            ).assertIsDisplayed()
        composeRule.onNodeWithTag(REMOTE_LOCK_ALL_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(REMOTE_NEW_BLOCK_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(REMOTE_LIST_TAG).performScrollToNode(hasTestTag(REMOTE_UNLINK_TAG))
        composeRule.onNodeWithTag(REMOTE_UNLINK_TAG).assertIsDisplayed()
        composeRule.onRoot().captureRoboImage("src/test/screenshots/RemoteEmpty.png")
    }

    @Test
    fun emptyCardsAreHiddenOnceThereAreRows() {
        show(ready())
        composeRule.onNodeWithTag(REMOTE_BLOCKS_EMPTY_TAG).assertDoesNotExist()
        composeRule.onNodeWithTag(REMOTE_APPS_EMPTY_TAG).assertDoesNotExist()
    }

    @Test
    fun onlyTheSectionWithoutRowsShowsItsEmptyCard() {
        show(ready(blocks = emptyList()))
        composeRule.onNodeWithTag(REMOTE_BLOCKS_EMPTY_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(REMOTE_APPS_EMPTY_TAG).assertDoesNotExist()
    }

    @Test
    fun offlineHeaderHidesTheAppInUse() {
        show(ready(online = false))
        composeRule.onNodeWithText("Pixel 7a · 64% battery · Last seen 3 h ago").assertIsDisplayed()
        composeRule.onNodeWithText("Using YouTube now").assertDoesNotExist()
        composeRule.onRoot().captureRoboImage("src/test/screenshots/RemoteOffline.png")
    }

    @Test
    fun tamperAlertCardRemindsAndDismisses() {
        val reminded = mutableListOf<RemoteAlertCard>()
        val dismissed = mutableListOf<RemoteAlertCard>()
        show(
            ready(alerts = listOf(accessibilityAlert)),
            RemoteActions(onRemind = { reminded += it }, onDismissProtection = { dismissed += it }),
        )
        composeRule.onNodeWithText("Needs your attention").assertIsDisplayed()
        composeRule.onNodeWithText("Protection off").assertIsDisplayed()
        composeRule.onNodeWithText("4 min ago").assertIsDisplayed()
        composeRule.onNodeWithText("Blocks are paused until this is back on.").assertIsDisplayed()
        composeRule.onNodeWithText("Accessibility").assertIsDisplayed()
        composeRule.onNodeWithText("Send reminder").assertIsDisplayed()
        composeRule.onRoot().captureRoboImage("src/test/screenshots/RemoteAlert.png")
        composeRule.onNodeWithTag(REMOTE_REMIND_TAG).performClick()
        composeRule.onNodeWithTag(REMOTE_DISMISS_TAG).performClick()
        assertEquals(listOf(accessibilityAlert), reminded)
        assertEquals(listOf(accessibilityAlert), dismissed)
    }

    @Test
    fun lostPermissionsShareOneCardThatNamesEachOnce() {
        val usage = RemoteAlertCard("a3", TamperKind.PERMISSION_LOST, "usage", LocalTime.of(10, 40), agoMins = 6)
        val again = accessibilityAlert.copy(id = "a4", agoMins = 9)
        show(ready(alerts = listOf(accessibilityAlert, usage, again)))
        composeRule.onNodeWithTag(REMOTE_ALERT_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("Blocks are paused until these are back on.").assertIsDisplayed()
        composeRule.onNodeWithText("Accessibility").assertIsDisplayed()
        composeRule.onNodeWithText("Usage access").assertIsDisplayed()
        composeRule.onNodeWithText("4 min ago").assertIsDisplayed()
    }

    @Test
    fun aSentReminderDisablesTheButton() {
        var reminds = 0
        show(
            ready(alerts = listOf(accessibilityAlert)).copy(reminded = setOf("a1")),
            RemoteActions(onRemind = { reminds++ }),
        )
        composeRule.onNodeWithText("Reminder sent").assertIsDisplayed()
        composeRule.onNodeWithTag(REMOTE_REMIND_TAG).performClick()
        assertEquals(0, reminds)
    }

    @Test
    fun aDismissedProtectionCardLeavesAPillThatBringsItBack() {
        var shows = 0
        show(ready().copy(tucked = listOf(accessibilityAlert)), RemoteActions(onShowProtection = { shows++ }))
        composeRule.onNodeWithText("Protection off · 1 permission").assertIsDisplayed()
        composeRule.onNodeWithTag(REMOTE_PILL_TAG).performClick()
        assertEquals(1, shows)
    }

    @Test
    fun onlyTheBusiestAndLockedAppsShowUntilAllAreAsked() {
        val many = List(8) { RemoteAppRow("p$it", "App $it", 80 - it, 0.5f, locked = it == 7) }
        show(ready(apps = many))
        composeRule.onNodeWithTag(remoteLockTag("p5")).assertDoesNotExist()
        composeRule.onNodeWithTag(remoteLockTag("p7")).assertExists()
        composeRule.onNodeWithTag(REMOTE_LIST_TAG).performScrollToNode(hasTestTag(REMOTE_ALL_APPS_TAG))
        composeRule.onNodeWithTag(REMOTE_ALL_APPS_TAG).performClick()
        composeRule.onNodeWithTag(REMOTE_LIST_TAG).performScrollToNode(hasTestTag(remoteLockTag("p5")))
        composeRule.onNodeWithTag(remoteLockTag("p5")).assertExists()
    }

    @Test
    fun aParentWithNotificationsOffIsWarned() {
        composeRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                Box(Modifier.width(360.dp).height(1600.dp)) {
                    RemoteDeviceScreen(ready(), { now }, RemoteActions(), notificationsOff = true)
                }
            }
        }
        composeRule.onNodeWithText("Notifications are off").assertIsDisplayed()
        composeRule.onNodeWithText("Turn on").assertIsDisplayed()
    }

    @Test
    fun anAlertThatIsNotAPermissionOnlyOffersDismiss() {
        show(ready(alerts = listOf(RemoteAlertCard("a2", TamperKind.UNLINKED, null, LocalTime.of(9, 0), agoMins = 90))))
        composeRule.onNodeWithText("Phone was unlinked").assertIsDisplayed()
        composeRule.onNodeWithTag(REMOTE_REMIND_TAG).assertDoesNotExist()
    }

    @Test
    fun unlockRequestCardOffersFourChoices() {
        val decisions = mutableListOf<Int>()
        show(ready(requests = listOf(askForMore)), RemoteActions(onDecide = { _, mins -> decisions += mins }))
        composeRule.onNodeWithText("Request").assertIsDisplayed()
        composeRule.onNodeWithText("2 min ago").assertIsDisplayed()
        composeRule.onNodeWithText("Aarav's phone wants 15 more minutes on Instagram.").assertIsDisplayed()
        composeRule.onRoot().captureRoboImage("src/test/screenshots/RemoteRequest.png")
        listOf("15m", "30m", "1h", "No").forEach { composeRule.onNodeWithText(it).performClick() }
        assertEquals(listOf(15, 30, 60, 0), decisions)
    }

    @Test
    fun theFocusCardOffersThreeSessionLengths() {
        val started = mutableListOf<Int>()
        show(ready(), RemoteActions(onStartFocus = { started += it }))
        composeRule.onNodeWithText("Start a focus session").assertIsDisplayed()
        listOf(25, 50, 90).forEach { composeRule.onNodeWithTag(remoteFocusTag(it)).performClick() }
        assertEquals(listOf(25, 50, 90), started)
    }

    @Test
    fun runningFocusCardShowsTheCountdownAndStops() {
        var stops = 0
        show(ready(focusEndsAt = now.plusSeconds(12 * 60 + 5)), RemoteActions(onStopFocus = { stops++ }))
        composeRule.onNodeWithText("Focus is on").assertIsDisplayed()
        composeRule.onNodeWithText("12:05 left · tap to stop").assertIsDisplayed()
        composeRule.onNodeWithTag(remoteFocusTag(50)).assertDoesNotExist()
        composeRule.onRoot().captureRoboImage("src/test/screenshots/RemoteFocusRunning.png")
        composeRule.onNodeWithTag(REMOTE_FOCUS_STOP_TAG).performClick()
        assertEquals(1, stops)
    }

    @Test
    fun aFocusSessionThatAlreadyEndedOffersTheLengthsAgain() {
        show(ready(focusEndsAt = now.minusSeconds(5)))
        composeRule.onNodeWithText("25 min").assertIsDisplayed()
    }

    @Test
    fun lockTileLocksEveryApp() {
        var locks = 0
        show(ready(), RemoteActions(onLockAll = { locks++ }))
        composeRule.onNodeWithText("Lock all apps").assertIsDisplayed()
        composeRule.onNodeWithText("Calls still work").assertIsDisplayed()
        composeRule.onNodeWithTag(REMOTE_LOCK_ALL_TAG).performClick()
        assertEquals(1, locks)
        composeRule.onRoot().captureRoboImage("src/test/screenshots/RemoteLocks.png")
    }

    @Test
    fun lockTileOfAnAllLockedPhoneUnlocks() {
        var unlocks = 0
        val locked = ready().let { it.copy(device = it.device.copy(allLocked = true)) }
        show(locked, RemoteActions(onUnlockAll = { unlocks++ }))
        composeRule.onNodeWithText("Unlock apps").assertIsDisplayed()
        composeRule.onNodeWithText("Everything is locked now").assertIsDisplayed()
        composeRule.onNodeWithTag(REMOTE_LOCK_ALL_TAG).performClick()
        assertEquals(1, unlocks)
    }

    @Test
    fun blockRowsToggleAndNewBlockOpensTheWizard() {
        val toggles = mutableListOf<Pair<String, Boolean>>()
        var newBlocks = 0
        show(ready(), RemoteActions(onBlockEnabled = { id, on -> toggles += id to on }, onNewBlock = { newBlocks++ }))
        composeRule.onNodeWithText("30 min a day").assertIsDisplayed()
        composeRule.onNodeWithText("Every day · 10:00 PM–7:00 AM").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("School night block").performClick()
        composeRule.onNodeWithTag(REMOTE_NEW_BLOCK_TAG).performClick()
        assertEquals(listOf("b2" to true), toggles)
        assertEquals(1, newBlocks)
    }

    @Test
    fun appLockTogglesShowLockedAppsAndSendTheChange() {
        val locks = mutableListOf<Pair<String, Boolean>>()
        show(ready(), RemoteActions(onLock = { app, on -> locks += app.pkg to on }))
        composeRule.onNodeWithTag(remoteLockTag("a.yt")).performClick()
        composeRule.onNodeWithTag(remoteLockTag("a.ig")).performClick()
        assertEquals(listOf("a.yt" to true, "a.ig" to false), locks)
    }

    @Test
    fun unlinkButtonUnlinksUnlessOneIsRunning() {
        var unlinks = 0
        show(ready(), RemoteActions(onUnlink = { unlinks++ }))
        composeRule.onNodeWithTag(REMOTE_LIST_TAG).performScrollToNode(hasTestTag(REMOTE_UNLINK_TAG))
        composeRule.onNodeWithTag(REMOTE_UNLINK_TAG).performClick()
        assertEquals(1, unlinks)
    }

    @Test
    fun loadingShowsOnlyTheBackButton() {
        show(RemoteUiState.Loading)
        composeRule.onNodeWithTag(LINK_BACK_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(REMOTE_UNLINK_TAG).assertDoesNotExist()
    }

    /** The crowded screen with en-XA text (longer and accented, as a translation is): it still draws. */
    @Test
    @Config(qualifiers = "en-rXA-w360dp-h1600dp-xhdpi")
    fun drawsWithPseudolocaleText() {
        show(ready(online = false, alerts = listOf(accessibilityAlert), requests = listOf(askForMore)))
        composeRule.onNodeWithTag(REMOTE_HERO_TAG).assertExists()
        composeRule.onNodeWithTag(REMOTE_REQUEST_TAG).assertExists()
    }
}
