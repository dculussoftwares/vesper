package com.dculus.vesper.core.blocking

import com.dculus.vesper.core.blocking.engine.EngineDispatcher
import com.dculus.vesper.core.blocking.standard.ActiveRules
import com.dculus.vesper.core.blocking.standard.InteractiveScreen
import com.dculus.vesper.core.usage.ResumeEvent
import com.dculus.vesper.core.usage.ResumeEventReader
import com.dculus.vesper.core.usage.UsageAccess
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Clock
import javax.inject.Inject

/**
 * Decides which accessibility window events may change the app in front.
 *
 * A window event only says that some window appeared: our own timer tab and block screen, a volume panel, a chat head
 * and a side bar all raise one with the app underneath still in use, and every phone maker adds its own. Android's
 * Usage Stats resume events only come from activities, so they say which app really is in front:
 *
 * - an event for a known activity is taken at once;
 * - any other window is taken only when the newest resume is for the same package. A starting app can show a window
 *   before it has resumed, so this is asked again over [CONFIRM_DELAYS_MS];
 * - [reconcile] picks up a switch the service never reported.
 *
 * Without Usage access there is nothing to ask, and events are taken as they come (the tracker still filters them).
 * Not thread safe: call from one thread (the service's main thread).
 */
class ForegroundVerifier
    @Inject
    internal constructor(
        private val tracker: ForegroundAppTracker,
        private val env: ForegroundEnvironment,
        private val reader: ResumeEventReader,
        private val usageAccess: UsageAccess,
        private val screen: InteractiveScreen,
        private val rules: ActiveRules,
        private val clock: Clock,
        @EngineDispatcher private val io: CoroutineDispatcher,
    ) {
        /** The newest resume seen, kept for an app that has stayed in front longer than [LOOKBACK_MS]. */
        private var lastResume: ResumeEvent? = null

        /** Window events are numbered, so a late confirmation never replaces a newer window that was accepted. */
        private var seen = 0L

        private var accepted = 0L

        fun onWindow(
            scope: CoroutineScope,
            packageName: String?,
            className: String?,
        ) {
            if (packageName.isNullOrEmpty() || className.isNullOrEmpty()) return
            val number = ++seen
            if (env.isActivity(packageName, className) == true || tracker.ignores(packageName, className)) {
                accept(number, packageName, className)
                return
            }
            val resets = tracker.resets
            scope.launch {
                for (wait in CONFIRM_DELAYS_MS) {
                    delay(wait)
                    val answer = resumed()
                    // A newer window was accepted, or the screen went off: this one is old news.
                    if (accepted > number || tracker.resets != resets) return@launch
                    if (answer.confirms(packageName)) {
                        accept(number, packageName, className)
                        return@launch
                    }
                }
                BlockingLog.log("Verify", "ignored $packageName/$className (not the resumed app)")
            }
        }

        private fun accept(
            number: Long,
            packageName: String,
            className: String,
        ) {
            tracker.onWindowStateChanged(packageName, className)
            // Also when it already was in front: that is newer news than any check still waiting.
            if (tracker.foreground.value?.packageName == packageName) accepted = number
        }

        private fun Answer.confirms(packageName: String): Boolean =
            when (this) {
                // Nothing to ask: take the event as it comes.
                Answer.NoAccess -> true

                is Answer.Resumed -> event.pkg == packageName

                // Access, but no history: only take it when there is no app in front for it to push out.
                Answer.NoHistory -> tracker.foreground.value == null
            }

        /** Every [RECONCILE_MS] while the screen is on and there are rules; runs until cancelled. */
        suspend fun reconcile() {
            combine(screen.interactive(), rules.hasActiveRules) { on, ruled -> on && ruled }
                .distinctUntilChanged()
                .collectLatest { active ->
                    while (active) {
                        delay(RECONCILE_MS)
                        reconcileOnce()
                    }
                }
        }

        private suspend fun reconcileOnce() {
            val resume = (resumed() as? Answer.Resumed)?.event ?: return
            // Older than what the tracker has: the service already knows better.
            val missed =
                resume.timeMillis > tracker.changedAtMillis &&
                    resume.pkg != tracker.foreground.value?.packageName
            if (!missed) return
            BlockingLog.log("Verify", "resumed without a window event: ${resume.pkg}/${resume.className}")
            accept(++seen, resume.pkg, resume.className)
        }

        /** What Usage Stats says about the activity resumed last. */
        private sealed interface Answer {
            data object NoAccess : Answer

            data object NoHistory : Answer

            data class Resumed(
                val event: ResumeEvent,
            ) : Answer
        }

        private suspend fun resumed(): Answer {
            if (!usageAccess.isGranted()) {
                lastResume = null
                return Answer.NoAccess
            }
            return try {
                val now = clock.millis()
                val newest = withContext(io) { reader.resumedSince(now - LOOKBACK_MS, now).lastOrNull() }
                val event = newest?.also { lastResume = it } ?: lastResume
                if (event == null) Answer.NoHistory else Answer.Resumed(event)
            } catch (e: SecurityException) {
                // Revoked between the check above and the read.
                BlockingLog.log("Verify", "no usage access: ${e.message}")
                Answer.NoAccess
            }
        }

        companion object {
            val CONFIRM_DELAYS_MS = listOf(0L, 150L, 400L, 1_000L, 2_500L)
            const val RECONCILE_MS = 2_000L
            const val LOOKBACK_MS = 10 * 60 * 1_000L
        }
    }
