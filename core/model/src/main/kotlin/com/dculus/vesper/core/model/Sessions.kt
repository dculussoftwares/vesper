package com.dculus.vesper.core.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

data class BreakSession(
    val startedAt: Instant,
    val endsAt: Instant,
    val lengthMins: Int,
    /** What it takes to end it early; [Strictness.TYPE] is not offered for breaks. */
    val strictness: Strictness = Strictness.OFF,
)

data class FocusSession(
    val startedAt: Instant,
    val endsAt: Instant,
    val lengthMins: Int,
)

data class LockedApp(
    val pkg: String,
    val target: BlockTarget,
    val since: Instant,
)

data class TemporaryAllowance(
    val pkg: String,
    val until: Instant,
)

data class Permissions(
    val usage: Boolean,
    val accessibility: Boolean,
    val overlay: Boolean,
    val notifications: Boolean,
    /** Battery optimisation exemption. Informational: never gates onboarding or blocking. */
    val batteryUnrestricted: Boolean = false,
    /**
     * False when [accessibility] is switched on in Settings but the service is not bound: Android does not rebind a
     * service whose process was killed, so Settings shows it on while it is dead. Defaults to true (no false alarms).
     */
    val accessibilityRunning: Boolean = true,
    /** The user set this app's battery use to "Restricted": nothing of it can run in the background. */
    val backgroundRestricted: Boolean = false,
) {
    /** Accessibility is switched on but its service is dead: the user must turn it off and on again. */
    val accessibilityStuck: Boolean get() = accessibility && !accessibilityRunning

    /** Accessibility is on and the service is bound: it can actually report the foreground app. */
    val accessibilityWorking: Boolean get() = accessibility && accessibilityRunning

    /**
     * What the standard engine needs to block. Accessibility is optional in both apps ("faster blocking"): without it
     * that engine uses Usage access and Display over other apps.
     */
    val canBlock: Boolean get() = usage && overlay && notifications

    /** Whether some engine can block: Accessibility, or the standard engine ([canBlock]). */
    val canBlockInEitherMode: Boolean get() = accessibilityWorking || canBlock
}

data class AppInfo(
    val pkg: String,
    val label: String,
    /** Only known for apps of this phone. */
    val category: AppCategory? = null,
)

data class DayUsage(
    val date: LocalDate,
    val totalMins: Int,
)

data class AppUsage(
    val pkg: String,
    val label: String,
    val mins: Int,
    val opens: Int,
)

enum class TamperKind { PERMISSION_LOST, UNLINKED, OFFLINE }

data class TamperAlert(
    val id: String,
    val kind: TamperKind,
    /** Set when [kind] is [TamperKind.PERMISSION_LOST]. */
    val permission: String?,
    val createdAt: Instant,
    val dismissed: Boolean,
    /** True once the phone says the permission is back; null when its Kids build does not report that. */
    val resolved: Boolean? = null,
)

enum class UnlockRequestStatus { PENDING, APPROVED, DENIED }

data class UnlockRequest(
    val id: String,
    val app: String,
    val minutes: Int,
    val status: UnlockRequestStatus,
    val createdAt: Instant,
)

data class LinkedDevice(
    val id: String,
    val name: String,
    val model: String,
    val battery: Int?,
    val currentApp: String?,
    val online: Boolean,
    val lastSeen: Instant?,
    val alerts: List<TamperAlert>,
    val requests: List<UnlockRequest>,
    val focusEndsAt: Instant?,
    /** Every app except the always-allowed ones is locked until the parent unlocks (`allLocked` on the device doc). */
    val allLocked: Boolean = false,
    /** Minutes of screen time the phone reported for today; null until it has reported any. */
    val todayMins: Int? = null,
    /** Android release of the phone (`Build.VERSION.RELEASE`); null until a Kids build that reports it has run. */
    val osVersion: String? = null,
    /** Minutes of use per local hour of today (24 entries of 0..60); null until the phone reports them. */
    val hourlyMins: List<Int>? = null,
    /** The phone's UTC offset in minutes as it last reported it; null for Kids builds that do not report one. */
    val utcOffsetMins: Int? = null,
    /**
     * Not heard from for at least 24 h (derived from [lastSeen]; no function watches for it). Possibly switched off,
     * out of battery or uninstalled: the parent sees "Offline for a while".
     */
    val longOffline: Boolean = false,
    /** [FAMILY_VERSION] the phone's Vesper Kids supports; null for builds without daily limit and bedtime. */
    val familyVersion: Int? = null,
)

/**
 * The calendar day on this phone at [now] (the key of its `usage/{date}` doc): its own reported UTC offset, or
 * [fallback] (the parent's zone) while it has not reported one.
 */
fun LinkedDevice?.localDate(
    now: Instant,
    fallback: ZoneId,
): LocalDate = localDateAt(this?.utcOffsetMins, now, fallback)

/** [localDate] for a bare offset (minutes east of UTC) that may be unknown. */
fun localDateAt(
    offset: Int?,
    now: Instant,
    fallback: ZoneId,
): LocalDate {
    val zone = if (offset != null) ZoneOffset.ofTotalSeconds(offset * SECONDS_PER_MINUTE) else fallback
    return now.atZone(zone).toLocalDate()
}

private const val SECONDS_PER_MINUTE = 60

/** True when the phone is offline for 24 h and no `offline` alert of its own is open, so the parent-side one counts. */
val LinkedDevice.hasDerivedOfflineAlert: Boolean
    get() = longOffline && alerts.none { it.kind == TamperKind.OFFLINE && !it.dismissed }

/** Undismissed alerts, the derived offline alert and pending unlock requests: the number on the phone's card. */
fun LinkedDevice.badgeCount(): Int =
    alerts.count { !it.dismissed } +
        (if (hasDerivedOfflineAlert) 1 else 0) +
        requests.count { it.status == UnlockRequestStatus.PENDING }
