@file:Suppress("MagicNumber")

package com.dculus.vesper.feature.devices

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dculus.vesper.core.ui.components.AppIconTile
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.PillButtonSize
import com.dculus.vesper.core.ui.components.PillButtonVariant
import com.dculus.vesper.core.ui.components.V5Card
import com.dculus.vesper.core.ui.components.V5Toggle
import com.dculus.vesper.core.ui.text.usageDuration
import com.dculus.vesper.core.ui.theme.VesperTheme

@Composable
internal fun AppRow(
    app: RemoteAppRow,
    actions: RemoteActions,
) {
    val c = VesperTheme.colors
    V5Card(Modifier.fillMaxWidth().testTag("remote_app_${app.pkg}"), radius = 28.dp, padding = 0.dp) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIconTile(app.pkg, 38.dp, label = app.label)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        app.label,
                        style = VesperTheme.type.label.copy(fontSize = 15.sp),
                        color = c.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        LocalResources.current.usageDuration(app.mins),
                        style = VesperTheme.type.body.copy(fontSize = 13.sp),
                        color = c.textSecondary,
                    )
                }
                Box(Modifier.fillMaxWidth().height(3.dp).background(c.track, RoundedCornerShape(2.dp))) {
                    Box(
                        Modifier
                            .fillMaxWidth(app.fraction)
                            .height(3.dp)
                            .background(if (app.locked) c.red else c.green, RoundedCornerShape(2.dp)),
                    )
                }
            }
            val label = stringResource(R.string.remote_lock_toggle, app.label)
            V5Toggle(
                checked = app.locked,
                onCheckedChange = { actions.onLock(app, it) },
                modifier = Modifier.testTag(remoteLockTag(app.pkg)).semantics { contentDescription = label },
            )
        }
    }
}

@Composable
internal fun AllAppsButton(
    expanded: Boolean,
    onClick: () -> Unit,
) {
    PillButton(
        stringResource(if (expanded) R.string.remote_apps_fewer else R.string.remote_apps_all),
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().testTag(REMOTE_ALL_APPS_TAG),
        variant = PillButtonVariant.White,
        size = PillButtonSize.Compact,
    )
}
