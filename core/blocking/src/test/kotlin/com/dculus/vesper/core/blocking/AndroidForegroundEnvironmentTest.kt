package com.dculus.vesper.core.blocking

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidForegroundEnvironmentTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val env = AndroidForegroundEnvironment(context)

    @Test
    fun anOwnWindowThatIsNotAnActivityIsToldApart() {
        assertEquals(false, env.isActivity(context.packageName, "android.widget.FrameLayout"))
    }

    @Test
    fun anotherPackagesUnknownClassCannotBeTold() {
        assertEquals(null, env.isActivity("com.instagram.android", "android.widget.FrameLayout"))
    }

    @Test
    fun ourOwnWindowDoesNotReplaceTheAppInFront() {
        val tracker = ForegroundAppTracker(env)
        tracker.onWindowStateChanged("com.instagram.android", "android.widget.FrameLayout")
        tracker.onWindowStateChanged(context.packageName, "android.widget.FrameLayout")
        assertEquals("com.instagram.android", tracker.foreground.value?.packageName)
    }

    /** The HyperOS volume panel, as HyperOS reports it over another app. */
    @Test
    fun theXiaomiVolumePanelDoesNotReplaceTheAppInFront() {
        val tracker = ForegroundAppTracker(env)
        tracker.onWindowStateChanged("com.instagram.android", "android.widget.FrameLayout")
        tracker.onWindowStateChanged("miui.systemui.plugin", "android.widget.FrameLayout")
        assertEquals("com.instagram.android", tracker.foreground.value?.packageName)
    }
}
