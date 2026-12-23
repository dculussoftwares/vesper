package com.dculus.vesper.core.model

import java.time.Instant

/** [PAUSE] does not forbid an app: a short pause shows each time it is opened. This phone only. */
enum class BlockType { LIMIT, CYCLE, SCHEDULE, NOW, PAUSE }

/** The pause lengths a [BlockType.PAUSE] block can have, in seconds. */
val PAUSE_SECONDS = listOf(5, 10, 20, 30)

const val DEFAULT_PAUSE_SECONDS = 10

enum class LimitPeriod { DAILY, HOURLY }

/**
 * How a "use, then lock" block counts time: [PER_APP] gives every app its own use/lock window, [TOTAL] shares one
 * window between all apps of the block.
 */
enum class CycleScope { PER_APP, TOTAL }

/** Package a [CycleScope.TOTAL] cycle state is stored under: the one shared window of the block. */
const val CYCLE_TOTAL_PKG = ""

enum class BlockSource { MANUAL, TEMPLATE, AI }

sealed interface BlockTarget {
    data object ThisPhone : BlockTarget

    data class Device(
        val deviceId: String,
    ) : BlockTarget
}

/** A pause is only for the person's own phone: a child's phone knows nothing of it. */
fun BlockType.isFor(target: BlockTarget): Boolean = this != BlockType.PAUSE || target == BlockTarget.ThisPhone

data class Block(
    val id: String,
    val target: BlockTarget,
    val type: BlockType,
    val name: String,
    /** Package names chosen one by one. What the block covers is [allApps]. */
    val apps: Set<String>,
    /** LIMIT */
    val limitMins: Int?,
    /** LIMIT */
    val period: LimitPeriod?,
    /** CYCLE */
    val useMins: Int?,
    /** CYCLE */
    val restMins: Int?,
    /** SCHEDULE; may cross midnight. */
    val range: TimeRange?,
    /** NOW */
    val durationMins: Int?,
    /** NOW */
    val startedAt: Instant?,
    /** Ignored for NOW. */
    val days: DaysOfWeek,
    val enabled: Boolean,
    val createdAt: Instant,
    val source: BlockSource,
    /** CYCLE */
    val cycleScope: CycleScope = CycleScope.PER_APP,
    /** This phone only; never sent to a child's phone. */
    val strictness: Strictness = Strictness.OFF,
    /** PAUSE */
    val pauseSecs: Int? = null,
    /** This phone only; never sent to a child's phone. */
    val categories: Set<AppCategory> = emptySet(),
    /**
     * The packages [categories] stand for on this phone, filled in by the repository when a block is read; never
     * stored. An app that was removed stays in it, so removing and reinstalling it frees nothing.
     */
    val categoryApps: Set<String> = emptySet(),
) {
    /** Every package the block covers: [apps] and those of its [categories]. */
    val allApps: Set<String> by lazy { if (categoryApps.isEmpty()) apps else apps + categoryApps }
}
