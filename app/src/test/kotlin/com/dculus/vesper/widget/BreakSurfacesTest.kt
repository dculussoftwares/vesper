package com.dculus.vesper.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.service.quicksettings.Tile
import androidx.test.core.app.ApplicationProvider
import com.dculus.vesper.MainActivity
import com.dculus.vesper.core.model.BreakSession
import com.dculus.vesper.navigation.LaunchSource
import com.dculus.vesper.navigation.openAppIntent
import com.dculus.vesper.navigation.takeBreakIntent
import com.dculus.vesper.navigation.takeBreakSource
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private val NOW: Instant = Instant.parse("2026-12-23T15:10:00Z")
private val RUNNING = BreakSession(NOW.minusSeconds(60), NOW.plusSeconds(1800), 30)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class BreakSurfacesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `the tile is active only while a break runs`() {
        assertEquals(TileUi(active = true, endsAt = RUNNING.endsAt), tileUi(RUNNING, NOW))
        assertEquals(TileUi(active = false, endsAt = null), tileUi(RUNNING, RUNNING.endsAt))
        assertEquals(TileUi(active = false, endsAt = null), tileUi(null, NOW))
    }

    @Test
    fun `the running tile says when the break ends`() {
        val tile = ReflectionHelpers.callConstructor(Tile::class.java)

        context.applyTo(tile, tileUi(RUNNING, NOW))

        assertEquals(Tile.STATE_ACTIVE, tile.state)
        assertEquals("Take a break", tile.label)
        assertNotNull(tile.subtitle)

        context.applyTo(tile, tileUi(null, NOW))

        assertEquals(Tile.STATE_INACTIVE, tile.state)
        assertNull(tile.subtitle)
        assertEquals("Take a break", tile.contentDescription)
    }

    @Test
    fun `a widget or tile tap asks the app for the break sheet`() {
        LaunchSource.entries.forEach { source ->
            val intent = takeBreakIntent(context, source)

            assertEquals(MainActivity::class.java.name, intent.component?.className)
            assertEquals(source, intent.takeBreakSource())
        }
    }

    @Test
    fun `nothing else asks for it`() {
        assertNull(openAppIntent(context).takeBreakSource())
        assertNull(Intent().takeBreakSource())
        assertNull((null as Intent?).takeBreakSource())
        // Reopened from the recent apps list: the old tap, not a new one.
        val old = takeBreakIntent(context, LaunchSource.TILE).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        assertNull(old.takeBreakSource())
    }

    @Test
    fun `offers to pin the widget only when the launcher can`() {
        val manager = shadowOf(context.getSystemService(AppWidgetManager::class.java))
        manager.setRequestPinAppWidgetSupported(false)
        assertNull(pinWidgetAction(context))

        manager.setRequestPinAppWidgetSupported(true)
        assertNotNull(pinWidgetAction(context))
    }
}
