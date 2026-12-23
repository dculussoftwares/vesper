@file:Suppress("MagicNumber")

package com.dculus.vesper.feature.devices

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.dculus.vesper.core.sync.clipDeviceName
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.PillButtonSize
import com.dculus.vesper.core.ui.components.PillButtonVariant
import com.dculus.vesper.core.ui.components.V5TextField
import com.dculus.vesper.core.ui.theme.VesperTheme

@Composable
internal fun RenameButton(onClick: () -> Unit) {
    PillButton(
        stringResource(R.string.remote_rename),
        onClick = onClick,
        modifier = Modifier.padding(top = VesperTheme.spacing.gap6).testTag(REMOTE_RENAME_TAG),
        variant = PillButtonVariant.Text,
        size = PillButtonSize.Medium,
    )
}

/** Asks for a new name for the phone; Save stays off until the name is changed and not blank. */
@Composable
internal fun RenameDialog(
    current: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val c = VesperTheme.colors
    var name by rememberSaveable { mutableStateOf(current) }
    val trimmed = name.trim()
    val shape = VesperTheme.shapes.cardLarge
    val spacing = VesperTheme.spacing
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .clip(shape)
                .background(c.surfaceRaised)
                .border(1.dp, c.hairline, shape)
                .padding(spacing.gap22),
            verticalArrangement = Arrangement.spacedBy(spacing.gap16),
        ) {
            Text(stringResource(R.string.remote_rename_title), style = VesperTheme.type.cardTitle, color = c.ink)
            V5TextField(
                value = name,
                onValueChange = { name = clipDeviceName(it) },
                placeholder = stringResource(R.string.remote_rename_placeholder),
                modifier = Modifier.testTag(REMOTE_RENAME_FIELD_TAG),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.gap8)) {
                PillButton(
                    text = stringResource(R.string.remote_rename_cancel),
                    onClick = onDismiss,
                    variant = PillButtonVariant.Secondary,
                    size = PillButtonSize.Sheet,
                    modifier = Modifier.weight(1f),
                )
                PillButton(
                    text = stringResource(R.string.remote_rename_save),
                    onClick = { onSave(trimmed) },
                    size = PillButtonSize.Sheet,
                    modifier = Modifier.weight(1f).testTag(REMOTE_RENAME_SAVE_TAG),
                    enabled = trimmed.isNotEmpty() && trimmed != current,
                )
            }
        }
    }
}

@Composable
internal fun UnlinkButton(
    busy: Boolean,
    onClick: () -> Unit,
) {
    PillButton(
        stringResource(R.string.remote_unlink),
        onClick = onClick,
        modifier = Modifier.padding(top = 6.dp).testTag(REMOTE_UNLINK_TAG),
        variant = PillButtonVariant.Text,
        size = PillButtonSize.Medium,
        enabled = !busy,
        loading = busy,
        textColor = VesperTheme.colors.destructive,
    )
}
