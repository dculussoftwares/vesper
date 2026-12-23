package com.dculus.vesper.widget

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.text.format.DateFormat
import com.dculus.vesper.R
import com.dculus.vesper.core.data.repository.BreakRepository
import com.dculus.vesper.core.model.BreakSession
import com.dculus.vesper.navigation.LaunchSource
import com.dculus.vesper.navigation.takeBreakIntent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Date
import javax.inject.Inject

/** What the tile shows: active while a break runs, with the time it ends. */
internal data class TileUi(
    val active: Boolean,
    val endsAt: Instant?,
)

internal fun tileUi(
    session: BreakSession?,
    now: Instant,
): TileUi {
    val end = runningBreakEnd(session, now)
    return TileUi(active = end != null, endsAt = end)
}

/** Writes [ui] onto [tile]. The caller calls `updateTile()`. */
internal fun Context.applyTo(
    tile: Tile,
    ui: TileUi,
) {
    val title = getString(R.string.tile_label)
    val until = ui.endsAt?.let { DateFormat.getTimeFormat(this).format(Date.from(it)) }
    tile.state = if (ui.active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
    val spoken = until?.let { getString(R.string.widget_break_until, it) }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        tile.label = title
        tile.subtitle = until?.let { getString(R.string.tile_until, it) }
    } else {
        // No subtitle yet: the end time takes the label's place.
        tile.label = spoken ?: title
    }
    tile.contentDescription = spoken ?: title
}

/** "Take a break" in Quick Settings. A tap only opens the app: it never starts or ends a break by itself. */
@AndroidEntryPoint
class TakeBreakTileService : TileService() {
    @Inject
    lateinit var breaks: BreakRepository

    @Inject
    lateinit var clock: Clock

    private var listening: Job? = null
    private val scope: CoroutineScope = MainScope()

    override fun onStartListening() {
        super.onStartListening()
        listening?.cancel()
        listening =
            scope.launch(Dispatchers.Main.immediate) {
                breaks.observe().collectLatest { session ->
                    val ui = tileUi(session, clock.instant())
                    show(ui)
                    // The shade may stay open past the end of the break.
                    ui.endsAt?.let {
                        delay(Duration.between(clock.instant(), it).toMillis())
                        show(TileUi(active = false, endsAt = null))
                    }
                }
            }
    }

    override fun onStopListening() {
        listening?.cancel()
        super.onStopListening()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun(::openApp) else openApp()
    }

    private fun show(ui: TileUi) {
        val tile = qsTile ?: return
        applyTo(tile, ui)
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated") // the PendingIntent form starts with Android 14
    private fun openApp() {
        val intent = takeBreakIntent(this, LaunchSource.TILE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(
                    this,
                    0,
                    intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
