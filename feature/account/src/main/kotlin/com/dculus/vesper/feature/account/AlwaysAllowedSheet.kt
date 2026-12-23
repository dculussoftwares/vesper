@file:Suppress("MagicNumber")

package com.dculus.vesper.feature.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dculus.vesper.core.blocking.strict.StrictChallengeSheet
import com.dculus.vesper.core.ui.components.AppIconTile
import com.dculus.vesper.core.ui.components.LoadingSpinner
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.PillButtonSize
import com.dculus.vesper.core.ui.components.PillButtonVariant
import com.dculus.vesper.core.ui.components.V5BottomSheet
import com.dculus.vesper.core.ui.components.V5TextField
import com.dculus.vesper.core.ui.components.V5Toggle
import com.dculus.vesper.core.ui.theme.V5Screen
import com.dculus.vesper.core.ui.theme.VesperTheme

internal const val ALWAYS_ALLOWED_SEARCH_TAG = "always_allowed_search"

internal fun alwaysAllowedTag(pkg: String) = "always_allowed_$pkg"

@Composable
internal fun AlwaysAllowedRoute(
    visible: Boolean,
    onDismiss: () -> Unit,
    viewModel: AlwaysAllowedViewModel = hiltViewModel(),
) {
    val apps by viewModel.apps.collectAsStateWithLifecycle()
    V5BottomSheet(visible = visible, onDismiss = onDismiss) {
        AlwaysAllowedContent(apps, viewModel::setAllowed, onDismiss)
    }
    StrictChallengeSheet(viewModel.strict)
}

/** The body of the "Always allowed apps" sheet: a search field and one switch per app. */
@Composable
internal fun ColumnScope.AlwaysAllowedContent(
    apps: List<AllowedAppUi>?,
    onAllowedChange: (pkg: String, allowed: Boolean) -> Unit,
    onDone: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val shown =
        remember(apps, query) { apps.orEmpty().filter { it.label.contains(query.trim(), ignoreCase = true) } }
    Text(
        stringResource(R.string.account_always_allowed),
        style = VesperTheme.type.heading,
        color = VesperTheme.colors.ink,
    )
    Text(
        stringResource(R.string.account_always_allowed_body),
        style = VesperTheme.type.body,
        color = VesperTheme.colors.textSecondary,
    )
    V5TextField(
        value = query,
        onValueChange = { query = it },
        placeholder = stringResource(R.string.account_always_allowed_search),
        modifier = Modifier.testTag(ALWAYS_ALLOWED_SEARCH_TAG),
    )
    if (apps == null) {
        LoadingSpinner()
    } else if (shown.isEmpty() && query.isNotBlank()) {
        Text(
            stringResource(R.string.account_always_allowed_no_match, query.trim()),
            style = VesperTheme.type.body,
            color = VesperTheme.colors.textSecondary,
        )
    }
    // Takes what the screen leaves over, so the button below stays reachable on small phones.
    LazyColumn(
        Modifier.weight(1f, fill = false).heightIn(max = 420.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(shown, key = { it.pkg }) { app -> AllowedAppRow(app) { onAllowedChange(app.pkg, it) } }
    }
    PillButton(
        stringResource(R.string.account_always_allowed_done),
        onDone,
        Modifier.fillMaxWidth(),
        PillButtonVariant.Secondary,
        PillButtonSize.Compact,
    )
}

@Composable
private fun AllowedAppRow(
    app: AllowedAppUi,
    onAllowedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .testTag(alwaysAllowedTag(app.pkg))
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = app.allowed, role = Role.Switch, onValueChange = onAllowedChange),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIconTile(app.pkg, size = 40.dp, label = app.label)
        Text(
            app.label,
            Modifier.weight(1f),
            style = VesperTheme.type.bodyL,
            color = VesperTheme.colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        V5Toggle(checked = app.allowed, onCheckedChange = null)
    }
}

@Preview(widthDp = 360, heightDp = 640)
@Composable
internal fun AlwaysAllowedContentPreview() {
    V5Screen(darkContent = false) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            AlwaysAllowedContent(
                apps =
                    listOf(
                        AllowedAppUi("com.google.android.apps.maps", "Maps", allowed = true),
                        AllowedAppUi("com.spotify.music", "Spotify", allowed = false),
                    ),
                onAllowedChange = { _, _ -> },
                onDone = {},
            )
        }
    }
}
