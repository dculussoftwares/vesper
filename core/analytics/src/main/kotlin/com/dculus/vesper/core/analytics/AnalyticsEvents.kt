package com.dculus.vesper.core.analytics

/**
 * Every event the app can send, and its property names. The dashboards in OpenPanel (project `vesper`) are built
 * on these names: rename one only together with the dashboards. Listed for people too in `docs/ANALYTICS.md`.
 */
object AnalyticsEvents {
    // Consent and lifecycle
    const val CONSENT_ACCEPTED = "consent_accepted"

    /** Anonymous: no id, only the app version. */
    const val CONSENT_DECLINED = "consent_declined"

    /** Anonymous, like [CONSENT_DECLINED]: sharing was on and was turned off in Account. */
    const val ANALYTICS_TURNED_OFF = "analytics_turned_off"
    const val APP_OPEN = "app_open"

    /** On the next start after a crash, ANR, native crash or low-memory kill. To our own server only. */
    const val APP_CRASH = "app_crash"
    const val SCREEN_VIEW = "screen_view"

    /** Once a day, for the previous day: screen time, unlocks, blocks that fired, active blocks, goal met. */
    const val DAILY_SUMMARY = "daily_summary"

    /** Once a day per top app of the previous day (at most 5): package and rounded minutes. */
    const val APP_USAGE_DAILY = "app_usage_daily"

    /** Once a day per app a block stopped the previous day (at most 5): package and how many times. */
    const val BLOCKED_APP_DAILY = "blocked_app_daily"

    // Onboarding
    const val SIGNUP_COMPLETED = "signup_completed"
    const val SIGNIN_COMPLETED = "signin_completed"
    const val AUTH_FAILED = "auth_failed"
    const val ACCOUNT_SKIPPED = "account_skipped"
    const val PERMISSION_GRANTED = "permission_granted"
    const val A11Y_DISCLOSURE = "a11y_disclosure"
    const val ONBOARDING_COMPLETED = "onboarding_completed"

    // Blocks
    const val WIZARD_OPENED = "wizard_opened"
    const val WIZARD_STEP = "wizard_step"
    const val BLOCK_CREATED = "block_created"
    const val BLOCK_EDITED = "block_edited"
    const val BLOCK_DELETED = "block_deleted"
    const val BLOCK_TOGGLED = "block_toggled"
    const val QUICK_LOCK = "quick_lock"
    const val BREAK_STARTED = "break_started"
    const val BREAK_ENDED = "break_ended"

    /** A strict block or break asked before it was loosened, and how that ended. */
    const val STRICT_CHALLENGE = "strict_challenge"

    /** The "pause before opening" screen was answered. No app name. */
    const val PAUSE_SHOWN_RESULT = "pause_shown_result"

    // Home screen widget and Quick Settings tile
    const val WIDGET_ADDED = "widget_added"
    const val WIDGET_BREAK_TAPPED = "widget_break_tapped"
    const val TILE_BREAK_TAPPED = "tile_break_tapped"

    // Family
    const val LINK_COMPLETED = "link_completed"
    const val LINK_FAILED = "link_failed"
    const val REQUEST_ANSWERED = "request_answered"
    const val REMOTE_LOCK = "remote_lock"
    const val FOCUS_STARTED = "focus_started"
    const val REMINDER_SENT = "reminder_sent"
    const val PHONE_UNLINKED = "phone_unlinked"

    // Insights and account
    const val INSIGHTS_RANGE = "insights_range"
    const val GOAL_CHANGED = "goal_changed"
    const val SIGN_OUT = "sign_out"
    const val ACCOUNT_DELETED = "account_deleted"

    object Props {
        const val APP_VERSION = "app_version"
        const val VERSION_CODE = "version_code"
        const val ANDROID_API = "android_api"
        const val LANGUAGE = "language"
        const val INSTALL_SOURCE = "install_source"
        const val DAYS_SINCE_INSTALL = "days_since_install"
        const val SIGNED_IN = "signed_in"
        const val LINKED_PHONES = "linked_phones"

        const val SCREEN = "screen"
        const val METHOD = "method"
        const val PERMISSION = "permission"
        const val CHOICE = "choice"
        const val GRANTED_COUNT = "granted_count"
        const val TYPE = "type"
        const val TARGET = "target"
        const val STEP = "step"
        const val APP_COUNT = "app_count"
        const val MINUTES = "minutes"
        const val ENABLED = "enabled"
        const val PACKAGE = "package"

        /** Comma-separated packages of the apps in a block (at most 10). */
        const val APPS = "apps"
        const val CATEGORIES = "categories"
        const val TEMPLATE = "template"
        const val EARLY = "early"
        const val REASON = "reason"
        const val DECISION = "decision"
        const val RANGE = "range"
        const val SCREEN_TIME_MINUTES = "screen_time_minutes"
        const val UNLOCKS = "unlocks"
        const val BLOCKS_FIRED = "blocks_fired"
        const val ACTIVE_BLOCKS = "active_blocks"
        const val GOAL_MET = "goal_met"
        const val RANK = "rank"
        const val COUNT = "count"
        const val KIND = "kind"

        /** Exception class names, outermost first. Never messages. */
        const val EXCEPTION = "exception"

        /** Our own stack frames, `;` separated. */
        const val FRAMES = "frames"

        const val STRICTNESS = "strictness"
        const val OUTCOME = "outcome"
        const val RESULT = "result"
    }
}
