@file:Suppress("MagicNumber")

package com.dculus.vesper.role

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dculus.vesper.R
import com.dculus.vesper.core.ui.icons.RoleIcons
import com.dculus.vesper.core.ui.icons.V5Icons
import com.dculus.vesper.core.ui.theme.V5Gradients
import com.dculus.vesper.core.ui.theme.V5Screen
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.dculus.vesper.core.ui.theme.glow
import com.dculus.vesper.core.ui.theme.v5NavigationBarPadding
import com.dculus.vesper.core.ui.theme.v5StatusBarPadding

internal const val ROLE_MINE_TAG = "role_mine"
internal const val ROLE_CHILD_TAG = "role_child"
internal const val ROLE_KIDS_LINK_TAG = "role_kids_link"

private const val KIDS_APP_URL = "https://play.google.com/store/apps/details?id=com.dculus.vesper.kids"

/**
 * First screen of a fresh install: is this a person's own phone, or their child's? Two equal cards, one tap each.
 * Under-13s are pointed at the separate Vesper Kids app, so this app's Play audience stays 13+.
 */
@Composable
fun RolePickerScreen(
    onMine: () -> Unit,
    onChild: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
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
                    .v5NavigationBarPadding(extra = 28.dp)
                    .padding(horizontal = VesperTheme.spacing.screenKids),
                verticalArrangement = Arrangement.spacedBy(VesperTheme.spacing.gap14),
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = VesperTheme.type.label.copy(fontSize = 16.sp, letterSpacing = 0.02.sp),
                    color = VesperTheme.colors.onGradient,
                )
                Text(
                    text = stringResource(R.string.role_headline),
                    style = VesperTheme.type.hero,
                    color = VesperTheme.colors.onGradient,
                    modifier = Modifier.padding(top = VesperTheme.spacing.gap22, bottom = VesperTheme.spacing.gap12),
                )
                RoleCard(
                    title = stringResource(R.string.role_mine),
                    description = stringResource(R.string.role_mine_hint),
                    icon = RoleIcons.person,
                    dark = false,
                    onClick = onMine,
                    tag = ROLE_MINE_TAG,
                )
                RoleCard(
                    title = stringResource(R.string.role_child),
                    description = stringResource(R.string.role_child_hint),
                    icon = RoleIcons.phone,
                    dark = true,
                    onClick = onChild,
                    tag = ROLE_CHILD_TAG,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = stringResource(R.string.role_kids_link),
                    style = VesperTheme.type.label.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                    color = VesperTheme.colors.onGradient,
                    textDecoration = TextDecoration.Underline,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .align(Alignment.CenterHorizontally)
                            .clickable(role = Role.Button) { uriHandler.openUri(KIDS_APP_URL) }
                            .padding(horizontal = VesperTheme.spacing.gap6, vertical = VesperTheme.spacing.gap12)
                            .testTag(ROLE_KIDS_LINK_TAG),
                )
                Text(
                    text = stringResource(R.string.role_body),
                    style = VesperTheme.type.label.copy(fontSize = 13.sp),
                    color = VesperTheme.colors.onGradient,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** One answer: the whole card is the button (a single TalkBack node), light for "mine", dark for "my child's". */
@Composable
private fun RoleCard(
    title: String,
    description: String,
    icon: ImageVector,
    dark: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    val colors = VesperTheme.colors
    val shape = VesperTheme.shapes.input
    val titleColor = if (dark) colors.onGradient else colors.ink
    val bodyColor = if (dark) colors.onInkMuted else colors.textSecondary
    val accent = if (dark) colors.lime else colors.greenLabel
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (dark) colors.ink else colors.surface)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(VesperTheme.spacing.gap18)
            .testTag(tag),
        verticalArrangement = Arrangement.spacedBy(VesperTheme.spacing.gap10),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(VesperTheme.spacing.gap12),
        ) {
            Box(
                Modifier
                    .size(VesperTheme.spacing.roundButtonSize)
                    .clip(VesperTheme.shapes.tag)
                    .background(if (dark) colors.onGradient.copy(alpha = 0.14f) else colors.onlineBackground),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    icon,
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(accent),
                    modifier = Modifier.size(24.dp),
                )
            }
            Text(
                text = title,
                style = VesperTheme.type.bodyL.copy(fontSize = 21.sp, fontWeight = FontWeight.Bold),
                color = titleColor,
                modifier = Modifier.weight(1f),
            )
            Image(
                V5Icons.arrow,
                contentDescription = null,
                colorFilter = ColorFilter.tint(accent),
                modifier = Modifier.size(20.dp),
            )
        }
        Text(text = description, style = VesperTheme.type.bodyL.copy(fontSize = 15.sp), color = bodyColor)
    }
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
internal fun RolePickerScreenPreview() {
    VesperTheme { RolePickerScreen(onMine = {}, onChild = {}) }
}
