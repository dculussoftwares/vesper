package com.dculus.vesper.kids.monitoring

import com.dculus.vesper.core.blocking.engine.EngineHealthMonitor
import com.dculus.vesper.core.blocking.permissions.PermissionChecks
import com.dculus.vesper.core.model.Permissions
import com.dculus.vesper.core.sync.AlertPermission
import com.dculus.vesper.core.sync.DeviceAuth
import com.dculus.vesper.core.sync.DeviceTarget
import com.dculus.vesper.core.sync.FakeChildAlertsRepository
import com.dculus.vesper.core.sync.RemoteCommand
import com.dculus.vesper.core.testing.TestClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

@OptIn(ExperimentalCoroutinesApi::class)
class PermissionWatcherTest {
    private val target = DeviceTarget("parent-1", "device-1")
    private val granted = Permissions(usage = true, accessibility = true, overlay = true, notifications = true)
    private val none = Permissions(usage = false, accessibility = false, overlay = false, notifications = false)
    private var current = granted
    private val checks =
        object : PermissionChecks {
            override fun read() = current

            override fun installerPackage(): String? = null
        }
    private val signedIn =
        object : DeviceAuth {
            override val uid = flowOf<String?>("child")

            override suspend fun ensureSignedIn() = "child"
        }
    private val history =
        object : PermissionHistory {
            val granted = mutableSetOf<String>()

            override fun everGranted(): Set<String> = granted.toSet()

            override fun markGranted(permissions: Collection<String>) {
                granted += permissions
            }
        }
    private val alerts = FakeChildAlertsRepository()

    private fun watcher() = PermissionWatcher(checks, EngineHealthMonitor(TestClock()), alerts, signedIn, history)

    private val watcher = watcher()
    private var state = WatchState()

    private suspend fun check() = watcher.check(target, state)

    @Test
    fun aPermissionThatComesBackClosesItsAlertOnce() =
        runTest {
            current = granted.copy(usage = false)
            history.markGranted(listOf(AlertPermission.USAGE))
            check()
            assertEquals(listOf(AlertPermission.USAGE), alerts.open)
            assertFalse(AlertPermission.USAGE in alerts.resolved.flatten())
            current = granted
            check()
            check()
            assertEquals(1, alerts.resolved.count { AlertPermission.USAGE in it })
        }

    @Test
    fun nothingIsRaisedWhileEverythingIsGranted() =
        runTest {
            check()
            assertEquals(emptyList(), alerts.calls)
        }

    @Test
    fun accessibilityNeverOnIsNotLostWhileTheStandardEngineBlocks() =
        runTest {
            current = granted.copy(accessibility = false)
            check()
            assertEquals(emptyList(), alerts.calls)
        }

    @Test
    fun permissionsNeverOnAreNotLostWhileAccessibilityBlocks() =
        runTest {
            current = Permissions(usage = false, accessibility = true, overlay = false, notifications = false)
            check()
            assertEquals(emptyList(), alerts.calls)
        }

    @Test
    fun aPhoneThatCannotBlockReportsWhatTheStandardEngineIsMissingEvenIfItWasNeverOn() =
        runTest {
            current = none
            repeat(3) { check() }
            // Not Accessibility: it is optional.
            val missing = listOf(AlertPermission.USAGE, AlertPermission.OVERLAY, AlertPermission.NOTIFICATIONS)
            assertEquals(missing, alerts.calls)
            assertEquals(missing, alerts.open)
        }

    @Test
    fun onlyTheMissingPermissionIsReportedWhenThePhoneCannotBlock() =
        runTest {
            current = granted.copy(accessibility = false, overlay = false)
            check()
            assertEquals(listOf(AlertPermission.OVERLAY), alerts.calls)
        }

    @Test
    fun losingTheStandardEngineWithoutAccessibilityReportsOnlyWhatWasLost() =
        runTest {
            current = granted.copy(accessibility = false)
            check()
            assertEquals(emptyList(), alerts.calls)
            current = current.copy(overlay = false)
            check()
            assertEquals(listOf(AlertPermission.OVERLAY), alerts.calls)
        }

    @Test
    fun accessibilityThatWasOnAndIsLostIsReportedWhileTheStandardEngineStillBlocks() =
        runTest {
            check()
            current = granted.copy(accessibility = false)
            check()
            assertEquals(listOf(AlertPermission.ACCESSIBILITY), alerts.calls)
        }

    @Test
    fun aLostAccessibilityServiceRaisesOneAlertEvenAfterManyChecks() =
        runTest {
            check()
            current = granted.copy(accessibility = false)
            repeat(5) { check() }
            assertEquals(listOf(AlertPermission.ACCESSIBILITY), alerts.calls)
            assertEquals(listOf(AlertPermission.ACCESSIBILITY), alerts.open)
        }

    @Test
    fun anAccessibilitySwitchThatIsOnButDeadIsALostAccessibility() =
        runTest {
            check()
            current = granted.copy(accessibilityRunning = false)
            repeat(3) { check() }
            // The same wire value as a switched-off Accessibility: Firestore rules only know these names.
            assertEquals(listOf(AlertPermission.ACCESSIBILITY), alerts.calls)
        }

    @Test
    fun aDeadServiceIsReportedEvenWhenTheWatcherNeverSawItGranted() =
        runTest {
            current = granted.copy(accessibilityRunning = false)
            check()
            assertEquals(listOf(AlertPermission.ACCESSIBILITY), alerts.calls)
        }

    @Test
    fun aDeadServiceThatComesBackBeforeTheConfirmReadIsNotAnnounced() =
        runTest {
            check()
            current = granted.copy(accessibilityRunning = false)
            val pending = launch { check() }
            advanceTimeBy(LOSS_CONFIRM_MILLIS - 1)
            current = granted
            pending.join()
            assertEquals(emptyList(), alerts.calls)
        }

    @Test
    fun aLossThatIsBackBeforeTheConfirmReadIsNotAnnounced() =
        runTest {
            check()
            current = granted.copy(accessibility = false)
            val pending = launch { check() }
            advanceTimeBy(LOSS_CONFIRM_MILLIS - 1)
            assertEquals(emptyList(), alerts.calls)
            current = granted
            pending.join()
            assertEquals(emptyList(), alerts.calls)
        }

    @Test
    fun aPermissionLostDuringTheWaitGetsItsOwnConfirmWait() =
        runTest {
            check()
            current = granted.copy(accessibility = false)
            val pending = launch { check() }
            advanceTimeBy(1)
            current = granted.copy(accessibility = false, usage = false)
            pending.join()
            assertEquals(listOf(AlertPermission.ACCESSIBILITY), alerts.calls)
            check()
            assertEquals(listOf(AlertPermission.ACCESSIBILITY, AlertPermission.USAGE), alerts.calls)
        }

    @Test
    fun aRaisedPermissionSeenRestoredBeforeTheWaitAlertsAgain() =
        runTest {
            check()
            current = granted.copy(accessibility = false)
            check()
            // Accessibility is back at the first read, then off again while usage is being confirmed.
            current = granted.copy(usage = false)
            val pending = launch { check() }
            advanceTimeBy(1)
            current = granted.copy(accessibility = false, usage = false)
            pending.join()
            check()
            assertEquals(
                listOf(AlertPermission.ACCESSIBILITY, AlertPermission.USAGE, AlertPermission.ACCESSIBILITY),
                alerts.calls,
            )
        }

    @Test
    fun everyLostPermissionGetsItsOwnAlert() =
        runTest {
            check()
            current = none
            check()
            assertEquals(
                listOf(
                    AlertPermission.ACCESSIBILITY,
                    AlertPermission.USAGE,
                    AlertPermission.OVERLAY,
                    AlertPermission.NOTIFICATIONS,
                ),
                alerts.open,
            )
        }

    @Test
    fun theBatteryExemptionIsNotATamperAlert() =
        runTest {
            check()
            current = granted.copy(batteryUnrestricted = false)
            check()
            assertEquals(emptyList(), alerts.calls)
        }

    @Test
    fun aSecondLossIsAnotherAlertEvenIfTheFirstWasNotDismissed() =
        runTest {
            check()
            current = granted.copy(usage = false)
            check()
            current = granted
            check()
            current = granted.copy(usage = false)
            check()
            assertEquals(listOf(AlertPermission.USAGE, AlertPermission.USAGE), alerts.open)
        }

    @Test
    fun aPermissionFoundOffAfterARestartDoesNotDuplicateAnOpenAlert() =
        runTest {
            check()
            current = granted.copy(accessibility = false)
            check()
            // The service restarts: a new run knows nothing but the history on disk.
            state = WatchState()
            check()
            assertEquals(listOf(AlertPermission.ACCESSIBILITY), alerts.open)
            alerts.dismiss(AlertPermission.ACCESSIBILITY)
            state = WatchState()
            check()
            assertEquals(listOf(AlertPermission.ACCESSIBILITY), alerts.open)
        }

    @Test
    fun aFailedWriteIsTriedAgainAtTheNextCheck() =
        runTest {
            check()
            current = granted.copy(accessibility = false)
            alerts.failing = true
            check()
            assertEquals(emptyList(), alerts.open)
            alerts.failing = false
            check()
            assertEquals(listOf(AlertPermission.ACCESSIBILITY), alerts.open)
        }
}

class RemindPermissionHandlerTest {
    private val reminded = mutableListOf<Pair<String, String?>>()
    private var shown = true
    private val reminder =
        object : PermissionReminder {
            override fun remind(
                permission: String,
                parentName: String?,
            ): Boolean {
                reminded += permission to parentName
                return shown
            }
        }
    private val links =
        object : ParentLinkStore {
            override var parentName: String? = "Asha"
            override var parentUid: String? = "parent-1"
            override var deviceId: String? = "device-1"
        }

    @Test
    fun remindsTheChildAboutTheNamedPermission() =
        runTest {
            RemindPermissionHandler(reminder, links).handle(RemoteCommand.RemindPermission("accessibility"))
            assertEquals(listOf<Pair<String, String?>>("accessibility" to "Asha"), reminded)
        }

    @Test
    fun failsWhenThePhoneCannotShowTheReminderSoTheParentIsTold() =
        runTest {
            shown = false
            assertFailsWith<IllegalStateException> {
                RemindPermissionHandler(reminder, links).handle(RemoteCommand.RemindPermission("notifications"))
            }
        }
}
