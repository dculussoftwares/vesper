@file:Suppress("MagicNumber")

package com.dculus.vesper.role

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dculus.vesper.R
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.PillButtonSize
import com.dculus.vesper.core.ui.components.PillButtonVariant
import com.dculus.vesper.core.ui.theme.V5Gradients
import com.dculus.vesper.core.ui.theme.V5Screen
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.dculus.vesper.core.ui.theme.glow
import com.dculus.vesper.core.ui.theme.v5NavigationBarPadding
import com.dculus.vesper.core.ui.theme.v5StatusBarPadding

internal const val ROLE_MINE_TAG = "role_mine"
internal const val ROLE_CHILD_TAG = "role_child"

/** First screen of a fresh install: is this a parent's own phone, or a child's? Asked before anything else. */
@Composable
fun RolePickerScreen(
    onMine: () -> Unit,
    onChild: () -> Unit,
    modifier: Modifier = Modifier,
) {
    V5Screen(darkContent = true, modifier = modifier) {
        Box(Modifier.matchParentSize().glow(V5Gradients.welcome))
        BoxWithConstraints(Modifier.matchParentSize()) {
            val minHeight = maxHeight
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = minHeight)
                    .v5StatusBarPadding(extra = 24.dp)
                    .v5NavigationBarPadding(extra = 40.dp)
                    .padding(horizontal = 24.dp),
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = VesperTheme.type.label.copy(fontSize = 16.sp, letterSpacing = 0.02.sp),
                    color = VesperTheme.colors.onGradient,
                )
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
                ) {
                    Text(
                        text = stringResource(R.string.role_headline),
                        style = VesperTheme.type.hero,
                        color = VesperTheme.colors.onGradient,
                    )
                    Text(
                        text = stringResource(R.string.role_body),
                        style = VesperTheme.type.bodyL.copy(fontWeight = FontWeight.Medium, fontSize = 18.sp),
                        color = VesperTheme.colors.onGradient,
                        modifier = Modifier.widthIn(max = 290.dp),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    RoleChoice(
                        title = stringResource(R.string.role_mine),
                        hint = stringResource(R.string.role_mine_hint),
                        variant = PillButtonVariant.White,
                        onClick = onMine,
                        tag = ROLE_MINE_TAG,
                    )
                    RoleChoice(
                        title = stringResource(R.string.role_child),
                        hint = stringResource(R.string.role_child_hint),
                        variant = PillButtonVariant.Glass,
                        onClick = onChild,
                        tag = ROLE_CHILD_TAG,
                    )
                }
            }
        }
    }
}

@Composable
private fun RoleChoice(
    title: String,
    hint: String,
    variant: PillButtonVariant,
    onClick: () -> Unit,
    tag: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PillButton(
            text = title,
            onClick = onClick,
            variant = variant,
            size = PillButtonSize.Large,
            modifier = Modifier.testTag(tag),
        )
        Text(
            text = hint,
            style = VesperTheme.type.label,
            color = VesperTheme.colors.onGradient,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
    }
}
