package com.dculus.vesper.core.ui.components

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import com.dculus.vesper.core.model.AppCategory
import com.dculus.vesper.core.ui.R

/** "Social", "Games" or "Video". */
fun categoryName(
    resources: Resources,
    category: AppCategory,
): String =
    resources.getString(
        when (category) {
            AppCategory.SOCIAL -> R.string.sf_category_social
            AppCategory.GAMES -> R.string.sf_category_games
            AppCategory.VIDEO -> R.string.sf_category_video
        },
    )

/**
 * What a block with categories covers: "Social apps", "Social apps and Game apps" or "Social apps and 2 more".
 * [otherApps] counts the apps chosen one by one that no chosen category holds. [categories] must not be empty.
 */
fun categoryAppsText(
    resources: Resources,
    categories: Set<AppCategory>,
    otherApps: Int,
): String {
    val names = categories.sorted().map { resources.getString(appsOf(it)) }
    val more = names.size - 1 + otherApps
    return when {
        more == 0 -> names[0]
        otherApps == 0 && names.size == 2 -> resources.getString(R.string.sf_category_apps_pair, names[0], names[1])
        else -> resources.getQuantityString(R.plurals.sf_category_apps_more, more, names[0], more)
    }
}

@Composable
fun categoryAppsText(
    categories: Set<AppCategory>,
    otherApps: Int,
): String = categoryAppsText(LocalResources.current, categories, otherApps)

private fun appsOf(category: AppCategory): Int =
    when (category) {
        AppCategory.SOCIAL -> R.string.sf_category_social_apps
        AppCategory.GAMES -> R.string.sf_category_game_apps
        AppCategory.VIDEO -> R.string.sf_category_video_apps
    }
