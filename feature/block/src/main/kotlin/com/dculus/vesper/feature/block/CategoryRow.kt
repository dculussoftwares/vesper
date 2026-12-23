@file:Suppress("MagicNumber")

package com.dculus.vesper.feature.block

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dculus.vesper.core.model.AppCategory
import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.ui.components.categoryName
import com.dculus.vesper.core.ui.theme.V5Screen
import com.dculus.vesper.core.ui.theme.VesperTheme

fun wizardCategoryTag(category: AppCategory): String = "wizard_category_${category.name.lowercase()}"

private val CategoryRadius = 22.dp

/** The three category cards above the app grid, and what choosing one means. */
@Composable
internal fun CategoryRow(
    state: WizardUiState,
    onToggle: (AppCategory) -> Unit,
) {
    val c = VesperTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
            AppCategory.entries.forEach { category ->
                CategoryCard(
                    category = category,
                    installed = state.apps.count { it.category == category },
                    selected = category in state.draft.categories,
                    onToggle = { onToggle(category) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
        val style = VesperTheme.type.body.copy(fontSize = 13.sp)
        Text(stringResource(R.string.block_category_hint), style = style, color = c.textSecondary)
        // A time limit is one budget for everything in the block; the other types say it on the rules step.
        if (state.draft.type == BlockType.LIMIT && state.draft.categories.isNotEmpty()) {
            Text(stringResource(R.string.block_category_shared_limit), style = style, color = c.textSecondary)
        }
    }
}

@Composable
private fun CategoryCard(
    category: AppCategory,
    installed: Int,
    selected: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = VesperTheme.colors
    val shape = RoundedCornerShape(CategoryRadius)
    Column(
        modifier =
            modifier
                .heightIn(min = 64.dp)
                .clip(shape)
                .background(c.surface)
                .then(if (selected) Modifier.border(2.dp, c.ink, shape) else Modifier)
                .testTag(wizardCategoryTag(category))
                .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle() })
                .padding(horizontal = 8.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Text(
            categoryName(LocalResources.current, category),
            style = VesperTheme.type.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
            color = c.ink,
            textAlign = TextAlign.Center,
        )
        Text(
            if (installed == 0) {
                stringResource(R.string.block_category_none)
            } else {
                pluralStringResource(R.plurals.block_category_apps, installed, installed)
            },
            style = VesperTheme.type.body.copy(fontSize = 12.sp),
            color = c.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Preview(widthDp = 360)
@Composable
internal fun CategoryRowPreview() {
    V5Screen(darkContent = false) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            CategoryRow(
                WizardUiState(
                    draft = WizardUiState().draft.copy(categories = setOf(AppCategory.SOCIAL)),
                    apps = listOf(TargetApp("com.instagram.android", "Instagram", 0, AppCategory.SOCIAL)),
                ),
            ) {}
        }
    }
}
