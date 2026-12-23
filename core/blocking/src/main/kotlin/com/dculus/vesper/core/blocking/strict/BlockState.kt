package com.dculus.vesper.core.blocking.strict

import com.dculus.vesper.core.blocking.engine.AppUsageProvider
import com.dculus.vesper.core.blocking.engine.CycleStateStore
import com.dculus.vesper.core.blocking.evaluator.CycleKey
import com.dculus.vesper.core.blocking.evaluator.CycleState
import com.dculus.vesper.core.blocking.evaluator.Decision
import com.dculus.vesper.core.blocking.evaluator.EvaluationContext
import com.dculus.vesper.core.blocking.evaluator.RuleEvaluator
import com.dculus.vesper.core.blocking.evaluator.cycleKey
import com.dculus.vesper.core.model.Block
import com.dculus.vesper.core.model.BlockType
import kotlinx.coroutines.CancellationException
import java.time.ZonedDateTime

/** What a block is doing right now, for [StrictGate]. */
internal class BlockState(
    private val usage: AppUsageProvider,
    private val cycles: CycleStateStore,
) {
    /** Whether [block] is stopping one of its apps right now, by the same rules the engine enforces. */
    suspend fun isInForce(
        block: Block,
        now: ZonedDateTime,
    ): Boolean =
        try {
            val used = if (block.type == BlockType.LIMIT) usage.usage(block.allApps, now) else emptyMap()
            val states = cycleStates(block)
            block.allApps.any { pkg ->
                val context =
                    EvaluationContext(
                        now = now,
                        pkg = pkg,
                        blocks = listOf(block),
                        usage = used,
                        cycleStates = states,
                    )
                RuleEvaluator.evaluate(context) is Decision.Block
            }
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught", "SwallowedException") e: Exception,
        ) {
            // Not knowing must not open a locked block; the emergency unlock is still there.
            true
        }

    private suspend fun cycleStates(block: Block): Map<CycleKey, CycleState> {
        if (block.type != BlockType.CYCLE) return emptyMap()
        val states = mutableMapOf<CycleKey, CycleState>()
        block.allApps
            .map(block::cycleKey)
            .distinct()
            .forEach { key -> cycles.load(key)?.let { states[key] = it } }
        return states
    }

    /** A changed "use, then lock" rule starts over, which would end a running rest or refill a window. */
    suspend fun losesProgress(
        old: Block,
        new: Block,
        now: ZonedDateTime,
    ): Boolean {
        val restarts =
            old.type == BlockType.CYCLE &&
                (old.useMins != new.useMins || old.restMins != new.restMins || old.cycleScope != new.cycleScope)
        return restarts &&
            cycleStates(old).values.any { state ->
                state.usedMs > 0 || state.lockedUntil?.let { it > now.toInstant() } == true
            }
    }
}
