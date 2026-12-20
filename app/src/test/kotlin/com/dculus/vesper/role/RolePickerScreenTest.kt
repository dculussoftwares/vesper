package com.dculus.vesper.role

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xxhdpi")
class RolePickerScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `each answer is one tap`() {
        val answers = mutableListOf<String>()
        composeRule.setContent { RolePickerScreen(onMine = { answers += "mine" }, onChild = { answers += "child" }) }
        composeRule.onNodeWithTag(ROLE_MINE_TAG).performScrollTo().performClick()
        composeRule.onNodeWithTag(ROLE_CHILD_TAG).performScrollTo().performClick()
        assertEquals(listOf("mine", "child"), answers)
    }
}
