package com.dculus.vesper.core.blocking.screen

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.dculus.vesper.core.blocking.BlockingLog
import com.dculus.vesper.core.blocking.evaluator.BlockReason
import com.dculus.vesper.core.blocking.evaluator.Decision
import com.dculus.vesper.core.ui.theme.VesperTheme
import dagger.hilt.android.AndroidEntryPoint
import java.time.Clock
import java.time.Instant
import java.util.Optional
import javax.inject.Inject

/** What the block screen is asked to show. Travels in the launch intent. */
data class BlockRequest(
    val pkg: String,
    val appLabel: String?,
    val decision: Decision.Block,
    /** Identifies one launch; a request whose token is no longer current is stale and gets dropped. */
    val token: Long = 0L,
) {
    fun toIntent(context: Context): Intent =
        Intent(context, BlockActivity::class.java)
            .putExtra(EXTRA_PKG, pkg)
            .putExtra(EXTRA_LABEL, appLabel)
            .putExtra(EXTRA_REASON, decision.reason.name)
            .putExtra(EXTRA_BLOCK_ID, decision.blockId)
            .putExtra(EXTRA_UNTIL, decision.until?.toEpochMilli() ?: NO_END)
            .putExtra(EXTRA_TOKEN, token)
            .putExtra(EXTRA_PAUSE_SECS, decision.pauseSecs ?: NO_PAUSE)

    companion object {
        private const val EXTRA_PKG = "pkg"
        private const val EXTRA_LABEL = "label"
        private const val EXTRA_REASON = "reason"
        private const val EXTRA_BLOCK_ID = "blockId"
        private const val EXTRA_UNTIL = "untilMs"
        private const val EXTRA_TOKEN = "token"
        private const val EXTRA_PAUSE_SECS = "pauseSecs"
        private const val NO_END = -1L
        private const val NO_PAUSE = 0

        fun from(intent: Intent?): BlockRequest? {
            val pkg = intent?.getStringExtra(EXTRA_PKG)
            val reason =
                intent?.getStringExtra(EXTRA_REASON)?.let { n ->
                    BlockReason.entries.firstOrNull { it.name == n }
                }
            if (intent == null || pkg == null || reason == null) return null
            val until = intent.getLongExtra(EXTRA_UNTIL, NO_END).takeIf { it != NO_END }?.let(Instant::ofEpochMilli)
            return BlockRequest(
                pkg,
                intent.getStringExtra(EXTRA_LABEL),
                Decision.Block(
                    reason,
                    intent.getStringExtra(EXTRA_BLOCK_ID),
                    until,
                    intent.getIntExtra(EXTRA_PAUSE_SECS, NO_PAUSE).takeIf { it != NO_PAUSE },
                ),
                intent.getLongExtra(EXTRA_TOKEN, 0L),
            )
        }
    }
}

/** Visible-state flag so [BlockScreenLauncher] can tell whether a background launch was allowed. */
internal object BlockScreenState {
    @Volatile
    var visible: Boolean = false

    /** The activity instance that set [visible]; only it may clear it (an old instance can stop late). */
    @Volatile
    var visibleOwner: Any? = null

    /** Token of the launch the launcher currently stands behind; 0 = none. */
    @Volatile
    var activeToken: Long = 0L

    /** Set by the launcher: the activity made it on screen, so a fallback overlay is no longer needed. */
    @Volatile
    var onVisible: (() -> Unit)? = null

    /** Set by the launcher: the activity of this launch token was stopped without finishing (pushed behind). */
    @Volatile
    var onPushedBack: ((Long) -> Unit)? = null

    /** Token 0 is for launches that don't go through the launcher. */
    fun accepts(token: Long): Boolean = token == 0L || token == activeToken
}

/**
 * Shown on top of a blocked app. Own task, not in recents. Back and the button go to the home screen;
 * the screen finishes itself as soon as the decision turns to Allow (checked every second).
 */
@AndroidEntryPoint
class BlockActivity : ComponentActivity() {
    @Inject lateinit var decisionSource: BlockDecisionSource

    @Inject lateinit var clock: Clock

    @Inject lateinit var extras: Optional<BlockScreenExtras>

    private var request by mutableStateOf<BlockRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val first = BlockRequest.from(intent)
        if (first == null || !BlockScreenState.accepts(first.token)) {
            finish()
            return
        }
        request = first
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        setContent { VesperTheme { Content() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val next = BlockRequest.from(intent)
        if (next == null || !BlockScreenState.accepts(next.token)) {
            finishAndRemoveTask()
        } else {
            request = next
        }
    }

    override fun onStart() {
        super.onStart()
        // A launch that went stale between onCreate and now must not claim the screen from a newer one.
        if (request?.token?.let(BlockScreenState::accepts) != true) {
            finishAndRemoveTask()
            return
        }
        BlockScreenState.visibleOwner = this
        BlockScreenState.visible = true
        BlockingLog.log("BlockActivity", "visible for ${request?.pkg}")
        BlockScreenState.onVisible?.invoke()
    }

    override fun onStop() {
        if (BlockScreenState.visibleOwner === this) {
            BlockingLog.log("BlockActivity", "stopped")
            BlockScreenState.visible = false
            BlockScreenState.visibleOwner = null
            if (!isFinishing) request?.token?.let { BlockScreenState.onPushedBack?.invoke(it) }
        }
        super.onStop()
    }

    @Composable
    private fun Content() {
        val current = request ?: return
        BackHandler {
            // Back on the pause screen is "Don't open".
            if (current.decision.reason == BlockReason.PAUSE) decisionSource.answerPause(current.pkg, false)
            goHome()
        }
        BlockHost(
            request = current,
            decisionSource = decisionSource,
            clock = clock,
            extras = extras.orElse(null),
            onGoHome = ::goHome,
            onAllow = ::finishAndRemoveTask,
            onOpenApp = {
                openApp(current.pkg)
                finishAndRemoveTask()
            },
        )
    }

    private fun goHome() {
        startActivity(homeIntent())
        finishAndRemoveTask()
    }
}

internal fun homeIntent(): Intent =
    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
