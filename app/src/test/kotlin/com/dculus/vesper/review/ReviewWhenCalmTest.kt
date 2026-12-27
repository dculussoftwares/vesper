package com.dculus.vesper.review

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ReviewWhenCalmTest {
    @get:Rule
    val compose = createComposeRule()

    private var onHome by mutableStateOf(false)
    private var asked = 0
    private val owner =
        object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this)
        }

    private fun show() {
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                ReviewWhenCalm(onHome = onHome, isCalm = { true }, ask = { asked++ })
            }
        }
    }

    private fun pass(millis: Long) {
        compose.mainClock.advanceTimeBy(millis)
        compose.waitForIdle()
    }

    @Test
    fun asksOnlyAfterHomeHasSettled() {
        onHome = true
        show()

        pass(REVIEW_CALM_MILLIS / 2)
        assertEquals(0, asked)
        pass(REVIEW_CALM_MILLIS)
        assertEquals(1, asked)
    }

    @Test
    fun neverAsksAwayFromHome() {
        show()

        pass(REVIEW_CALM_MILLIS * 2)

        assertEquals(0, asked)
    }

    @Test
    fun leavingHomeStartsOver() {
        onHome = true
        show()
        pass(REVIEW_CALM_MILLIS / 2)

        compose.runOnUiThread {
            onHome = false
            Snapshot.sendApplyNotifications()
        }
        compose.mainClock.advanceTimeByFrame()
        pass(REVIEW_CALM_MILLIS)

        assertEquals(0, asked)
    }

    @Test
    fun aPausedScreenIsNotAsked() {
        onHome = true
        show()
        pass(REVIEW_CALM_MILLIS / 2)

        compose.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.STARTED }
        compose.mainClock.advanceTimeByFrame()
        pass(REVIEW_CALM_MILLIS)

        assertEquals(0, asked)
    }
}
