package com.dculus.vesper.core.blocking

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Turns raw window-state events into a stable [foreground] value.
 *
 * Ignored events: our own block screen, System UI (notification shade, recents overlay), keyboards,
 * system overlays that report as windows (vendor volume pop-ups, side panels), windows that aren't activities
 * (dialogs, popups) and consecutive duplicates (except the first event after
 * the block screen was shown).
 */
@Singleton
class ForegroundAppTracker
    @Inject
    constructor(
        private val env: ForegroundEnvironment,
    ) {
        private val _foreground = MutableStateFlow<ForegroundApp?>(null)

        /** The current foreground app, or `null` while the screen is off or nothing has been seen yet. */
        val foreground: StateFlow<ForegroundApp?> = _foreground.asStateFlow()

        @Volatile private var blockScreenUp = false

        /** Goes up whenever [foreground] changes, so a check still in flight can tell it has been overtaken. */
        @Volatile var revision = 0
            private set

        /** When [foreground] last changed (epoch millis). */
        @Volatile var changedAtMillis = 0L
            private set

        /** Whether [onWindowStateChanged] would drop this event. */
        fun ignores(
            packageName: String,
            className: String,
        ): Boolean = ignoreReason(packageName, className) != null

        fun onWindowStateChanged(
            packageName: String?,
            className: String?,
        ) {
            if (packageName.isNullOrEmpty() || className.isNullOrEmpty()) return
            val reason = ignoreReason(packageName, className)
            if (reason != null) {
                BlockingLog.log("Tracker", "ignored $packageName/$className ($reason)")
                return
            }
            blockScreenUp = false
            BlockingLog.log("Tracker", "foreground $packageName/$className")
            changed()
            _foreground.value = ForegroundApp(packageName, changedAtMillis)
        }

        private fun changed() {
            revision++
            changedAtMillis = env.nowMillis()
        }

        /**
         * The block screen was put in front of the foreground app. Its own window events are ignored, so the next
         * event for that same app (reopened from recents, say) is a real re-entry and must not be dropped as a
         * duplicate.
         */
        fun onBlockScreenShown() {
            blockScreenUp = true
        }

        private fun ignoreReason(
            packageName: String,
            className: String,
        ): String? =
            when {
                packageName == SYSTEM_UI_PACKAGE -> "system ui"
                packageName == env.ownPackage && className == BLOCK_SCREEN_CLASS -> "block screen"
                packageName in env.imePackages() -> "keyboard"
                packageName in OVERLAY_PACKAGES -> "system overlay"
                OVERLAY_CLASS.containsMatchIn(className) -> "dialog or popup"
                env.isActivity(packageName, className) == false -> "not an activity"
                _foreground.value?.packageName == packageName && !blockScreenUp -> "duplicate"
                else -> null
            }

        /** Screen turned off: nobody is using an app, so time must not be counted. */
        fun onScreenOff() {
            BlockingLog.log("Tracker", "screen off / reset")
            blockScreenUp = false
            changed()
            _foreground.value = null
        }

        companion object {
            const val SYSTEM_UI_PACKAGE = "com.android.systemui"

            /**
             * Vendor (vivo, Xiaomi) overlays that raise window events while an app is in front. The activity lookup
             * can't see other packages, so without this the volume pop-up would count as the app and stop its timer.
             */
            private val OVERLAY_PACKAGES =
                setOf(
                    "com.vivo.systemuiplugin",
                    "com.vivo.upslide",
                    "com.vivo.nightpearl",
                    "com.vivo.card",
                    "com.vivo.fingerprintui",
                    "miui.systemui.plugin",
                )

            /** Class names that are dialogs or popups, never an app's screen. */
            private val OVERLAY_CLASS = Regex("(Dialog|Popup)")

            /** Class name of the block screen activity (`screen.BlockActivity`). */
            const val BLOCK_SCREEN_CLASS = "com.dculus.vesper.core.blocking.screen.BlockActivity"
        }
    }
