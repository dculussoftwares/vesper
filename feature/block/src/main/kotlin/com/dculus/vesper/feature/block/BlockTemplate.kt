package com.dculus.vesper.feature.block

import com.dculus.vesper.core.model.AppCategory
import com.dculus.vesper.core.model.BlockDraft
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.KnownApps
import com.dculus.vesper.core.model.Strictness
import com.dculus.vesper.core.model.TimeRange
import com.dculus.vesper.core.model.isFor

/** Wizard step that picks the apps (prototype `wizStep` 2). */
const val WIZARD_STEP_APPS = 2

/** Wizard step that sets the rules (prototype `wizStep` 3). */
const val WIZARD_STEP_RULES = 3

/** The hours of the Exam mode, Study time and Bedtime templates, shown on their cards. */
internal val EXAM_MODE_RANGE = TimeRange.parse("09:00–21:00")
internal val STUDY_TIME_RANGE = TimeRange.parse("16:00–20:00")
internal val BEDTIME_RANGE = TimeRange.parse("22:00–07:00")

/** The "Start from a template" cards (prototype `templates`). [id] is the `BlockWizard.prefill` value. */
enum class BlockTemplate(
    val id: String,
    val type: BlockType,
    /** Prototype app ids, mapped to packages through [KnownApps]. */
    val appIds: List<String>,
    /** Whole app categories the template blocks. Only this phone has categories. */
    val categories: Set<AppCategory> = emptySet(),
) {
    /** No video: students use it for lessons. */
    EXAM_MODE("exam_mode", BlockType.SCHEDULE, emptyList(), setOf(AppCategory.SOCIAL, AppCategory.GAMES)),
    MINDFUL_SCROLLING("mindful_scrolling", BlockType.CYCLE, listOf("instagram", "youtube", "reddit")),
    STUDY_TIME("study_time", BlockType.SCHEDULE, listOf("instagram", "youtube", "reddit")),
    SOCIAL_LIMIT("social_limit", BlockType.LIMIT, listOf("instagram", "reddit", "x")),
    BEDTIME("bedtime", BlockType.SCHEDULE, KnownApps.packages.keys.toList()),
    PAUSE("pause_before_opening", BlockType.PAUSE, listOf("instagram", "youtube", "reddit")),
    ;

    /** Whether the template is offered for [target]: a child's phone has no categories. */
    fun isFor(target: BlockTarget): Boolean =
        type.isFor(target) && (categories.isEmpty() || target == BlockTarget.ThisPhone)

    companion object {
        fun fromId(id: String?): BlockTemplate? = entries.firstOrNull { it.id == id }
    }
}

/** The wizard state a template opens with, and the step it opens at. */
data class TemplatePrefill(
    val draft: BlockDraft,
    val startStep: Int,
)

/**
 * The prototype's `openWizard({...})` for this template. Template apps that are not in [installedPackages] are
 * dropped; with no app and no category left there is nothing to review, so the wizard opens at the app picker instead
 * of the rules.
 */
fun BlockTemplate.prefill(
    target: BlockTarget,
    installedPackages: Set<String>,
): TemplatePrefill {
    val apps =
        appIds
            .mapNotNull { KnownApps.packages[it] }
            .filterTo(linkedSetOf()) { it in installedPackages }
    val base = BlockDraft(target = target, type = type, apps = apps, categories = categories)
    val draft =
        when (this) {
            BlockTemplate.EXAM_MODE -> {
                base.copy(range = EXAM_MODE_RANGE, days = DaysOfWeek.ALL, strictness = Strictness.WAIT)
            }

            BlockTemplate.MINDFUL_SCROLLING -> {
                base.copy(use = 10, rest = 30, days = DaysOfWeek.ALL)
            }

            BlockTemplate.STUDY_TIME -> {
                base.copy(range = STUDY_TIME_RANGE, days = DaysOfWeek.WEEKDAYS)
            }

            BlockTemplate.SOCIAL_LIMIT -> {
                base.copy(mins = 30, days = DaysOfWeek.ALL)
            }

            BlockTemplate.BEDTIME -> {
                base.copy(range = BEDTIME_RANGE, days = DaysOfWeek.ALL)
            }

            BlockTemplate.PAUSE -> {
                base.copy(days = DaysOfWeek.ALL)
            }
        }
    val nothingChosen = apps.isEmpty() && categories.isEmpty()
    return TemplatePrefill(draft, if (nothingChosen) WIZARD_STEP_APPS else WIZARD_STEP_RULES)
}
