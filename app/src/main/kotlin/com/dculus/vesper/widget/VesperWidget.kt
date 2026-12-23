// The compose-rules "add a default" fix writes Compose's `Modifier`, which a GlanceModifier parameter cannot take.
@file:Suppress("ktlint:compose:modifier-without-default-check")

package com.dculus.vesper.widget

import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.preview.ExperimentalGlancePreviewApi
import androidx.glance.preview.Preview
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.dculus.vesper.R
import com.dculus.vesper.core.ui.components.categoryAppsText
import com.dculus.vesper.core.ui.text.ruleDuration
import com.dculus.vesper.core.ui.theme.V5Colors
import com.dculus.vesper.navigation.LaunchSource
import com.dculus.vesper.navigation.openAppIntent
import com.dculus.vesper.navigation.takeBreakIntent
import java.time.Instant
import java.util.Date

private val SMALL = DpSize(110.dp, 110.dp)
private val MEDIUM = DpSize(250.dp, 110.dp)

/** The v5 theme is light only: an opaque card reads the same on light and dark wallpapers. */
private val colors = V5Colors()
private val ink = ColorProvider(colors.ink)
private val secondary = ColorProvider(colors.textSecondary)

/**
 * Today's screen time against the goal, the limits closest to running out and "Take a break". It only opens the
 * app: nothing on it can end a break or change a block. The numbers are from the last refresh, not live.
 */
class VesperWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM))

    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        val loader = widgetEntryPoint(context).widgetLoader()
        val first = loader.load()
        val open = openAppIntent(context)
        val takeBreak = takeBreakIntent(context, LaunchSource.WIDGET)
        provideContent {
            val state by loader.state.collectAsState()
            WidgetContent(state ?: first, open, takeBreak)
        }
    }
}

@Composable
internal fun WidgetContent(
    state: WidgetState,
    open: Intent,
    takeBreak: Intent,
) {
    val medium = LocalSize.current.width >= MEDIUM.width
    Box(
        GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(ColorProvider(colors.surface))
            .cornerRadius(28.dp)
            .clickable(actionStartActivity(open))
            .padding(12.dp),
    ) {
        if (medium) {
            Row(GlanceModifier.fillMaxSize()) {
                TodayColumn(state, takeBreak, GlanceModifier.width(120.dp).fillMaxHeight())
                Spacer(GlanceModifier.width(12.dp))
                LimitsColumn(state, GlanceModifier.defaultWeight().fillMaxHeight())
            }
        } else {
            TodayColumn(state, takeBreak, GlanceModifier.fillMaxSize())
        }
    }
}

@Composable
private fun TodayColumn(
    state: WidgetState,
    takeBreak: Intent,
    modifier: GlanceModifier,
) {
    val context = LocalContext.current
    Column(modifier) {
        val time = state.screenTime
        if (time == null) {
            Text(
                context.getString(R.string.widget_no_access),
                style = TextStyle(color = ink, fontSize = 13.sp),
                maxLines = 3,
                modifier = GlanceModifier.defaultWeight(),
            )
        } else {
            val total = context.resources.ruleDuration(time.totalMins)
            val goal = context.resources.ruleDuration(time.goalMins)
            val description = context.getString(R.string.widget_screen_time_description, total, goal)
            Column(GlanceModifier.defaultWeight().semantics { contentDescription = description }) {
                Text(
                    context.getString(R.string.widget_today),
                    style = TextStyle(color = secondary, fontSize = 12.sp),
                    maxLines = 1,
                )
                Text(
                    total,
                    style = TextStyle(color = ink, fontSize = 22.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                Text(
                    context.getString(R.string.widget_goal, goal),
                    style = TextStyle(color = secondary, fontSize = 12.sp),
                    maxLines = 1,
                )
            }
        }
        val end = state.breakEndsAt
        if (end == null) TakeBreakButton(takeBreak) else BreakUntil(end)
    }
}

@Composable
private fun TakeBreakButton(takeBreak: Intent) {
    val context = LocalContext.current
    Pill(
        text = context.getString(R.string.widget_take_break),
        background = colors.ink,
        content = ColorProvider(colors.onGradient),
        modifier = GlanceModifier.clickable(actionStartActivity(takeBreak)),
    )
}

/** While a break runs there is nothing to tap here but the app itself. */
@Composable
private fun BreakUntil(end: Instant) {
    val context = LocalContext.current
    val time = DateFormat.getTimeFormat(context).format(Date.from(end))
    Pill(
        text = context.getString(R.string.widget_break_until, time),
        background = colors.track,
        content = ink,
        modifier = GlanceModifier,
    )
}

@Composable
private fun Pill(
    text: String,
    background: Color,
    content: ColorProvider,
    modifier: GlanceModifier,
) {
    Box(
        modifier
            .fillMaxWidth()
            .height(36.dp)
            .background(ColorProvider(background))
            .cornerRadius(18.dp)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style =
                TextStyle(
                    color = content,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                ),
            maxLines = 2,
        )
    }
}

@Composable
private fun LimitsColumn(
    state: WidgetState,
    modifier: GlanceModifier,
) {
    val context = LocalContext.current
    Column(modifier, verticalAlignment = Alignment.CenterVertically) {
        // Without usage access the other column already says what to do.
        if (state.screenTime == null) return@Column
        if (state.limits.isEmpty()) {
            Text(
                context.getString(R.string.widget_no_limits),
                style = TextStyle(color = secondary, fontSize = 13.sp),
                maxLines = 2,
            )
        } else {
            state.limits.forEach { LimitRow(it) }
        }
    }
}

@Composable
private fun LimitRow(row: LimitRowUi) {
    val context = LocalContext.current
    val name =
        if (row.categories.isNotEmpty()) {
            categoryAppsText(context.resources, row.categories, row.moreApps)
        } else if (row.moreApps == 0) {
            row.appLabel
        } else {
            context.resources.getQuantityString(R.plurals.widget_apps_more, row.moreApps, row.appLabel, row.moreApps)
        }
    val left =
        if (row.leftMins == 0) {
            context.getString(R.string.widget_used_up)
        } else {
            context.getString(R.string.widget_time_left, context.resources.ruleDuration(row.leftMins))
        }
    val description = context.getString(R.string.widget_limit_description, name, left)
    Column(GlanceModifier.fillMaxWidth().padding(vertical = 1.dp).semantics { contentDescription = description }) {
        Text(name, style = TextStyle(color = ink, fontSize = 12.sp, fontWeight = FontWeight.Medium), maxLines = 1)
        Text(left, style = TextStyle(color = secondary, fontSize = 11.sp), maxLines = 1)
    }
}

@Suppress("MagicNumber") // sample values
@OptIn(ExperimentalGlancePreviewApi::class)
@Preview(widthDp = 110, heightDp = 130)
@Preview(widthDp = 280, heightDp = 130)
@Composable
private fun WidgetPreview() {
    WidgetContent(
        state =
            WidgetState(
                breakEndsAt = null,
                screenTime = ScreenTimeUi(totalMins = 85, goalMins = 180),
                limits =
                    listOf(
                        LimitRowUi("a", "Instagram", 0, 0),
                        LimitRowUi("b", "YouTube", 2, 12),
                        LimitRowUi("c", "Reddit", 0, 45),
                    ),
            ),
        open = Intent(),
        takeBreak = Intent(),
    )
}
