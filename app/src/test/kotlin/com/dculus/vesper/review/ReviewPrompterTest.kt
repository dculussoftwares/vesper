package com.dculus.vesper.review

import android.app.Activity
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.dculus.vesper.core.data.db.BlockEventDao
import com.dculus.vesper.core.data.db.BlockEventEntity
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ReviewPrompterTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val now = Instant.parse("2026-06-20T12:00:00Z")
    private val activity = mockk<Activity>()
    private var launches = 0
    private var requested = 0
    private var requestFailure: Exception? = null
    private var launchFailure: Exception? = null
    private var fromPlay = true
    private var blockedDaysAgo = listOf(0L, 1L, 2L)

    private val client =
        object : ReviewClient {
            override suspend fun request(): ReviewFlow {
                requested++
                requestFailure?.let { throw it }
                return ReviewFlow {
                    launches++
                    launchFailure?.let { throw it }
                }
            }
        }
    private val install =
        object : InstallInfo {
            override fun firstInstalledAt(): Instant = now - Duration.ofDays(8)

            override fun fromPlay() = fromPlay
        }
    private val events =
        mockk<BlockEventDao> {
            every { observeBetween(any(), any()) } answers {
                flowOf(
                    blockedDaysAgo.map {
                        BlockEventEntity(
                            pkg = "a",
                            blockId = null,
                            reason = "LIMIT",
                            at =
                                now - Duration.ofDays(it),
                        )
                    },
                )
            }
        }

    private fun TestScope.store() =
        ReviewRequestStore(
            PreferenceDataStoreFactory.create(scope = backgroundScope) {
                File(folder.root, "review.preferences_pb")
            },
        )

    private fun prompter(
        store: ReviewRequestStore,
        at: Instant = now,
    ) = ReviewPrompter(client, install, store, events, Clock.fixed(at, ZoneOffset.UTC))

    @Test
    fun launchesAndRemembersTheRequest() =
        runTest {
            val store = store()

            prompter(store).askIfDue(activity) { true }

            assertEquals(1, launches)
            assertEquals(ReviewRequests(now, 1), store.read())
        }

    @Test
    fun doesNotAskAgainStraightAway() =
        runTest {
            val store = store()

            prompter(store).askIfDue(activity) { true }
            prompter(store).askIfDue(activity) { true }

            assertEquals(1, requested)
            assertEquals(1, store.read().count)
        }

    @Test
    fun countsEveryRequest() =
        runTest {
            val store = store()
            val later = now + Duration.ofDays(90)

            store.record(now)
            store.record(later)

            assertEquals(ReviewRequests(later, 2), store.read())
        }

    @Test
    fun aFailedRequestIsSilentAndNotRemembered() =
        runTest {
            val store = store()
            requestFailure = IOException("no Play")

            prompter(store).askIfDue(activity) { true }

            assertEquals(0, launches)
            assertEquals(ReviewRequests(null, 0), store.read())
        }

    @Test
    fun aFailedLaunchIsSilentAndCounted() =
        runTest {
            val store = store()
            launchFailure = IllegalStateException("gone")

            prompter(store).askIfDue(activity) { true }

            assertEquals(1, store.read().count)
        }

    @Test
    fun cancellationIsPassedOn() =
        runTest {
            val store = store()
            requestFailure = CancellationException("left Home")

            assertFailsWith<CancellationException> { prompter(store).askIfDue(activity) { true } }
        }

    @Test
    fun doesNotContactPlayWhenNotEligible() =
        runTest {
            val store = store()

            fromPlay = false
            prompter(store).askIfDue(activity) { true }
            fromPlay = true
            blockedDaysAgo = listOf(0L, 0L, 1L)
            prompter(store).askIfDue(activity) { true }

            assertEquals(0, requested)
            assertEquals(0, store.read().count)
        }

    @Test
    fun doesNothingWhileSomethingIsOverHome() =
        runTest {
            val store = store()

            prompter(store).askIfDue(activity) { false }

            assertEquals(0, requested)
        }

    @Test
    fun doesNotLaunchWhenThePersonMovedOnMeanwhile() =
        runTest {
            val store = store()

            prompter(store).askIfDue(activity) { requested == 0 }

            assertEquals(1, requested)
            assertEquals(0, launches)
            assertEquals(0, store.read().count)
        }
}
