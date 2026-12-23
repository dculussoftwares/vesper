@file:Suppress("MagicNumber", "LongMethod")

package com.dculus.vesper.feature.block

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dculus.vesper.core.model.AppCategory
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.ui.components.AppIconTile
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.V5TextField
import com.dculus.vesper.core.ui.components.categoryName
import com.dculus.vesper.core.ui.icons.V5Icons
import com.dculus.vesper.core.ui.theme.VesperTheme

private val AppTileRadius = 28.dp

@Composable
internal fun AppsStep(
    state: WizardUiState,
    actions: WizardActions,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val shownApps = remember(state.apps, query) { state.apps.filter { matchesSearch(it.label, query) } }
    val covered = state.coveredApps
    // The CTA floats over the grid so it stays reachable however far the list is scrolled.
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(start = ScreenPadding, end = ScreenPadding, bottom = CtaClearance),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "search") {
                V5TextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = stringResource(R.string.block_search_apps),
                    modifier = Modifier.padding(bottom = 4.dp).testTag(APPS_SEARCH_TAG),
                )
            }
            if (state.draft.target == BlockTarget.ThisPhone) {
                item(key = "categories") { CategoryRow(state, actions.onToggleCategory) }
            }
            if (shownApps.isEmpty() && query.isNotBlank()) {
                item(key = "no_match") { NoAppsMatch(query.trim()) }
            }
            items(shownApps.chunked(APP_COLUMNS), key = { it.first().pkg }) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { app ->
                        AppTile(
                            app = app,
                            selected = app.pkg in state.draft.apps || app.pkg in covered,
                            coveredBy = app.category.takeIf { app.pkg in covered },
                            onToggle = { actions.onToggleApp(app.pkg) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(APP_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        PillButton(
            text = ctaLabel(state),
            onClick = actions.onNext,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = ScreenPadding, vertical = 8.dp)
                    .fillMaxWidth()
                    .testTag(WIZARD_CTA_TAG),
            enabled = state.ready && state.hasSelection,
        )
    }
}

/** Bottom padding of a list under a floating CTA, so its last row scrolls clear of it. */
internal val CtaClearance = 88.dp

private const val APP_COLUMNS = 3

/** A white 112 dp tile: 48 dp icon and name; a selected one has a 2 dp inner ink ring and a check badge. */
@Composable
private fun AppTile(
    app: TargetApp,
    selected: Boolean,
    coveredBy: AppCategory?,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = VesperTheme.colors
    val shape = RoundedCornerShape(AppTileRadius)
    val note = coveredBy?.let { categoryName(LocalResources.current, it) }
    val noteState = note?.let { stringResource(R.string.block_category_selected_by, it) }
    Box(
        modifier =
            modifier
                .heightIn(min = 112.dp)
                .clip(shape)
                .background(c.surface)
                .then(if (selected) Modifier.border(2.dp, c.ink, shape) else Modifier)
                .testTag(wizardAppTag(app.pkg))
                .then(if (noteState != null) Modifier.semantics { stateDescription = noteState } else Modifier)
                .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle() }),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AppIconTile(app.pkg, size = 48.dp, label = app.label)
            Text(
                app.label,
                style = VesperTheme.type.body.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                color = c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            if (note != null) {
                Text(
                    note,
                    style = VesperTheme.type.body.copy(fontSize = 12.sp),
                    color = c.textSecondary,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                )
            }
        }
        if (selected) {
            Box(
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .size(22.dp)
                        .background(c.ink, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(V5Icons.checkBold, contentDescription = null, tint = c.onGradient, modifier = Modifier.size(12.dp))
            }
        }
    }
}
