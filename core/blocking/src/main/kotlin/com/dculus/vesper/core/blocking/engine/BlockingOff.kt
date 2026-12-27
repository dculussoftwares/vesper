package com.dculus.vesper.core.blocking.engine

import com.dculus.vesper.core.blocking.permissions.PermissionsRepository
import com.dculus.vesper.core.data.repository.BlockRepository
import com.dculus.vesper.core.data.repository.BreakRepository
import com.dculus.vesper.core.data.repository.LockedAppsRepository
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.BreakSession
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.Duration

/**
 * Whether to warn that blocking is off: this phone has something to enforce (a block that is on, a locked app or a
 * running break) and nothing can enforce it ([canBlockNow]). Follows the permissions, so it turns false by itself
 * once they are granted.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun observeBlockingOff(
    permissions: PermissionsRepository,
    blocks: BlockRepository,
    lockedApps: LockedAppsRepository,
    breaks: BreakRepository,
    clock: Clock,
): Flow<Boolean> =
    permissions
        .observe()
        .map(::canBlockNow)
        .distinctUntilChanged()
        .flatMapLatest { canBlock ->
            if (canBlock) {
                flowOf(false)
            } else {
                combine(
                    blocks.observeByTarget(BlockTarget.ThisPhone),
                    lockedApps.observeByTarget(BlockTarget.ThisPhone),
                    breaks.observe().flatMapLatest { it.running(clock) },
                ) { list, locked, onBreak -> onBreak || locked.isNotEmpty() || list.any { it.enabled } }
            }
        }.distinctUntilChanged()

/** True until the break ends (the stored session stays behind after that), then false. */
private fun BreakSession?.running(clock: Clock): Flow<Boolean> =
    flow {
        val left = this@running?.let { Duration.between(clock.instant(), it.endsAt).toMillis() } ?: 0L
        if (left > 0L) {
            emit(true)
            delay(left)
        }
        emit(false)
    }
