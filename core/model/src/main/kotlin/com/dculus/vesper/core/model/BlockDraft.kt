package com.dculus.vesper.core.model

/**
 * Wizard state for a block being created (prototype `wiz*` state); defaults match the prototype `openWizard`.
 */
data class BlockDraft(
    val target: BlockTarget = BlockTarget.ThisPhone,
    val type: BlockType = BlockType.LIMIT,
    /** Package names. */
    val apps: Set<String> = setOf(KnownApps.packages.getValue("instagram"), KnownApps.packages.getValue("youtube")),
    val period: LimitPeriod = LimitPeriod.DAILY,
    val mins: Int = 30,
    val use: Int = 10,
    val rest: Int = 30,
    val cycleScope: CycleScope = CycleScope.PER_APP,
    val range: TimeRange = TimeRange.parse("09:00–17:00"),
    val now: Int = 60,
    val days: DaysOfWeek = DaysOfWeek.WEEKDAYS,
    /** Used for this phone only. */
    val strictness: Strictness = Strictness.OFF,
    val pauseSecs: Int = DEFAULT_PAUSE_SECONDS,
    /** Used for this phone only. */
    val categories: Set<AppCategory> = emptySet(),
)
