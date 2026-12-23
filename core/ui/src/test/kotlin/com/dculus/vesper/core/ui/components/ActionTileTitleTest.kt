package com.dculus.vesper.core.ui.components

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.dculus.vesper.core.ui.theme.VesperTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xxhdpi")
class ActionTileTitleTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `a long word gets smaller instead of breaking in two`() {
        val title = "Bloquear\napps"
        composeRule.setContent {
            VesperTheme { ActionTile(title, onClick = {}, modifier = Modifier.width(160.dp)) }
        }

        val layouts = mutableListOf<TextLayoutResult>()
        composeRule
            .onNodeWithText(title, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }

        val layout = layouts.single()
        assertEquals("Bloquear", title.substring(0, layout.getLineEnd(0, visibleEnd = true)))
        assertEquals(2, layout.lineCount)
    }
}
