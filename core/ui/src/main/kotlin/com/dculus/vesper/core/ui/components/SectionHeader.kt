@file:Suppress("MagicNumber")

package com.dculus.vesper.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dculus.vesper.core.ui.theme.VesperTheme

/**
 * A section's name and what it is for, with an optional action on the right. Every tab uses this one header
 * so the sections of a screen read the same way as the Family tab's.
 */
@Composable
fun SectionHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    action: @Composable () -> Unit = {},
) {
    val c = VesperTheme.colors
    Row(
        modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = VesperTheme.type.cardTitle.copy(fontSize = 19.sp),
                color = c.ink,
                modifier = Modifier.semantics { heading() },
            )
            Text(subtitle, style = VesperTheme.type.body.copy(fontSize = 13.sp), color = c.textSecondary)
        }
        action()
    }
}

@Preview(widthDp = 390, heightDp = 120)
@Composable
internal fun SectionHeaderPreview() {
    VesperTheme {
        Column(Modifier.background(VesperTheme.colors.background)) {
            SectionHeader("Your blocks", "2 of 3 blocks on")
            SectionHeader("Templates", "Start from a ready-made block") {
                Text("Action", style = VesperTheme.type.label, color = VesperTheme.colors.ink)
            }
        }
    }
}
