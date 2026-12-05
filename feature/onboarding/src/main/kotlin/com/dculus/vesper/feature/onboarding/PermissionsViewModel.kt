package com.dculus.vesper.feature.onboarding

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dculus.vesper.core.analytics.Analytics
import com.dculus.vesper.core.analytics.AnalyticsEvents
import com.dculus.vesper.core.analytics.NoAnalytics
import com.dculus.vesper.core.blocking.permissions.PermissionsRepository
import com.dculus.vesper.core.data.repository.AccountProfileRepository
import com.dculus.vesper.core.data.repository.SettingsRepository
import com.dculus.vesper.core.model.Permissions
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import timber.log.Timber
import java.time.Clock
import java.time.Instant
import javax.inject.Inject

/** The rows of the system check. Which are required, and their order, depends on the host (see [PermissionsCopy]). */
internal enum class PermissionRow(
    @StringRes val title: Int,
    @StringRes val why: Int,
    val tag: String,
) {
    Usage(R.string.perms_usage_title, R.string.perms_usage_why, "usage"),
    Accessibility(R.string.perms_accessibility_title, R.string.perms_accessibility_why, "accessibility"),
    Overlay(R.string.perms_overlay_title, R.string.perms_overlay_why, "overlay"),
    Notifications(R.string.perms_notifications_title, R.string.perms_notifications_why, "notifications"),
    ;

    fun isGranted(permissions: Permissions): Boolean =
        when (this) {
            Usage -> permissions.usage
            Accessibility -> permissions.accessibilityWorking
            Overlay -> permissions.overlay
            Notifications -> permissions.notifications
        }
}

/** The phone app can block without Accessibility; the Kids app cannot. */
internal fun PermissionRow.isRequired(accessibilityRequired: Boolean): Boolean =
    this != PermissionRow.Accessibility || accessibilityRequired

/** Required rows first, in display order; an optional Accessibility row goes last. */
internal fun displayRows(accessibilityRequired: Boolean): List<PermissionRow> =
    if (accessibilityRequired) {
        PermissionRow.entries
    } else {
        PermissionRow.entries.filter { it != PermissionRow.Accessibility } + PermissionRow.Accessibility
    }

/** How many of the required rows are granted. */
internal fun Permissions.grantedCount(accessibilityRequired: Boolean = true): Int =
    PermissionRow.entries.count { it.isRequired(accessibilityRequired) && it.isGranted(this) }

internal fun requiredCount(accessibilityRequired: Boolean = true): Int =
    PermissionRow.entries.count { it.isRequired(accessibilityRequired) }

/** Analytics names of the permissions that are on in [now] but were off in [before]. */
internal fun newlyGranted(
    before: Permissions,
    now: Permissions,
): List<String> =
    buildList {
        if (now.usage && !before.usage) add("usage")
        if (now.accessibility && !before.accessibility) add("accessibility")
        if (now.overlay && !before.overlay) add("overlay")
        if (now.notifications && !before.notifications) add("notifications")
        if (now.batteryUnrestricted && !before.batteryUnrestricted) add("battery")
    }

/** What tapping Allow on Notifications should do. */
internal enum class NotificationStep { RequestRuntime, OpenSettings }

/** Live permission state for the system check. Rows update when the user returns from a Settings screen. */
@HiltViewModel
class PermissionsViewModel
    @Inject
    constructor(
        private val repository: PermissionsRepository,
        private val settings: SettingsRepository,
        profile: AccountProfileRepository,
        private val clock: Clock,
        private val analytics: Analytics = NoAnalytics,
    ) : ViewModel() {
        internal val permissions: StateFlow<Permissions> =
            repository
                .observe()
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), repository.current())

        /** First name for the "All set, {name}" toast; null without an account. */
        internal val firstName: StateFlow<String?> =
            profile
                .observeFirstName()
                .map { it?.trim()?.takeIf(String::isNotEmpty) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

        private var notificationRequests = 0

        init {
            // A permission that turns on while this screen is open (the person came back from Settings).
            viewModelScope.launch {
                var before: Permissions? = null
                repository.observe().collect { now ->
                    before?.let { newlyGranted(it, now).forEach(::trackGranted) }
                    before = now
                }
            }
        }

        private fun trackGranted(permission: String) =
            analytics.track(AnalyticsEvents.PERMISSION_GRANTED, mapOf(AnalyticsEvents.Props.PERMISSION to permission))

        /** The Accessibility disclosure was answered: "Agree and open Settings" or "No thanks". */
        internal fun trackDisclosure(agreed: Boolean) =
            analytics.track(
                AnalyticsEvents.A11Y_DISCLOSURE,
                mapOf(AnalyticsEvents.Props.CHOICE to if (agreed) "agreed" else "declined"),
            )

        /** The bottom button: "Start using Stay Focused" or, with switches still off, "Continue for now". */
        internal fun trackFinished(grantedCount: Int) =
            analytics.track(
                AnalyticsEvents.ONBOARDING_COMPLETED,
                mapOf(AnalyticsEvents.Props.GRANTED_COUNT to grantedCount),
            )

        /** Android 13+ sideloaded installs must allow restricted settings before Accessibility can be turned on. */
        internal fun needsRestrictedSettingsGuidance(): Boolean = repository.needsRestrictedSettingsGuidance()

        /**
         * The user tapped "Agree and open Settings": record when (Play consent record) and report whether it was
         * stored, so Settings only opens once the consent is on disk.
         */
        internal suspend fun recordAccessibilityConsent(): Boolean =
            try {
                settings.setAccessibilityConsentAt(Instant.now(clock))
                true
            } catch (e: CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                Timber.w(e, "Could not store the accessibility consent")
                false
            }

        /**
         * The runtime dialog is tried once; if it did not grant (the user said no, or Android no longer shows it),
         * or no runtime permission exists (below Android 13), the next tap opens the app's notification settings.
         */
        internal fun nextNotificationStep(runtimePermissionExists: Boolean): NotificationStep =
            if (runtimePermissionExists && notificationRequests++ == 0) {
                NotificationStep.RequestRuntime
            } else {
                NotificationStep.OpenSettings
            }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }
