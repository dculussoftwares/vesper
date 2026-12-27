package com.dculus.vesper.review

import android.app.Activity
import com.dculus.vesper.core.data.db.BlockEventDao
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import timber.log.Timber
import java.time.Clock
import javax.inject.Inject

/** Asks Google Play to show its rating card when [shouldAskForReview] says so. Failures are silent. */
class ReviewPrompter
    @Inject
    internal constructor(
        private val client: ReviewClient,
        private val install: InstallInfo,
        private val requests: ReviewRequestStore,
        private val blockEvents: BlockEventDao,
        private val clock: Clock,
    ) {
        /**
         * [isCalm] is checked again once Play has answered: the person may have moved on. A request counts from the
         * moment the flow is launched, whatever becomes of it.
         */
        @Suppress("TooGenericExceptionCaught") // Whatever Play does, the app carries on.
        suspend fun askIfDue(
            activity: Activity,
            isCalm: () -> Boolean,
        ) {
            try {
                if (!isCalm() || !shouldAskForReview(state(), clock.instant())) return
                val flow = client.request()
                if (!isCalm()) return
                requests.record(clock.instant())
                flow.launch(activity)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.i(e, "No in-app review")
            }
        }

        private suspend fun state(): ReviewState {
            val made = requests.read()
            val events = blockEvents.observeBetween(blockWindowStart(clock), clock.instant()).first()
            return ReviewState(
                fromPlay = install.fromPlay(),
                firstInstalledAt = install.firstInstalledAt(),
                blockDays = blockDays(events.map { it.at }, clock.zone),
                lastRequestAt = made.lastAt,
                requestCount = made.count,
            )
        }
    }
