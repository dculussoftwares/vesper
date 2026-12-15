package com.dculus.vesper.core.ui.components

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xxhdpi")
class BatteryGuidanceTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun manufacturerMapping() {
        val expected =
            mapOf(
                "Xiaomi" to OemFamily.XIAOMI,
                "Redmi" to OemFamily.XIAOMI,
                "POCO" to OemFamily.XIAOMI,
                "OPPO" to OemFamily.OPPO,
                "realme" to OemFamily.OPPO,
                "vivo" to OemFamily.VIVO,
                "samsung" to OemFamily.SAMSUNG,
                " OnePlus " to OemFamily.ONEPLUS,
                "HUAWEI" to OemFamily.HUAWEI,
                "HONOR" to OemFamily.HUAWEI,
                "motorola" to OemFamily.MOTOROLA,
                "TECNO" to OemFamily.TRANSSION,
                "Infinix" to OemFamily.TRANSSION,
                "itel" to OemFamily.TRANSSION,
                "Google" to OemFamily.GOOGLE,
                "Nothing" to OemFamily.GOOGLE,
                "Sony" to OemFamily.SONY,
                "ASUS" to OemFamily.ASUS,
                "Fairphone" to OemFamily.DEFAULT,
                "" to OemFamily.DEFAULT,
            )
        expected.forEach { (maker, family) -> assertEquals(maker, family, OemFamily.fromManufacturer(maker)) }
        assertEquals(OemFamily.DEFAULT, OemFamily.fromManufacturer(null))
    }

    @Test
    fun guideUrls() {
        assertEquals("https://dontkillmyapp.com/xiaomi", OemFamily.XIAOMI.guideUrl)
        assertEquals("https://dontkillmyapp.com", OemFamily.DEFAULT.guideUrl)
    }

    @Test
    fun stepsChangeAtEachAndroidVersionBoundary() {
        fun steps(
            family: OemFamily,
            sdk: Int,
        ) = ApplicationProvider
            .getApplicationContext<Context>()
            .resources
            .getStringArray(family.stepsRes(sdk))
            .toList()

        // Same list inside a range, a different one across each boundary.
        for (
        (family, boundaries) in
        mapOf(
            OemFamily.XIAOMI to listOf(30),
            OemFamily.OPPO to listOf(33),
            OemFamily.VIVO to listOf(30),
            OemFamily.SAMSUNG to listOf(31, 35),
            OemFamily.ONEPLUS to listOf(31, 33),
            OemFamily.GOOGLE to listOf(31),
            OemFamily.MOTOROLA to listOf(31),
        )
        ) {
            for (edge in boundaries) {
                assertNotEquals("$family at $edge", steps(family, edge - 1), steps(family, edge))
            }
            assertEquals(family.toString(), steps(family, 36), steps(family, 99))
        }
        assertEquals(steps(OemFamily.HUAWEI, 28), steps(OemFamily.HUAWEI, 36))
        // OnePlus on Android 12+ runs the ColorOS code base: the same steps as OPPO.
        assertEquals(steps(OemFamily.OPPO, 34), steps(OemFamily.ONEPLUS, 34))
        assertNotEquals(steps(OemFamily.OPPO, 30), steps(OemFamily.ONEPLUS, 30))
    }

    @Test
    fun everyFamilyAndVersionHasStepsNamingTheApp() {
        val resources = ApplicationProvider.getApplicationContext<Context>().resources
        for (family in OemFamily.entries) {
            for (sdk in listOf(26, 28, 29, 30, 31, 33, 34, 35, 36)) {
                val steps = resources.getStringArray(family.stepsRes(sdk))
                assertTrue("$family $sdk", steps.size in 2..5)
                assertTrue("$family $sdk names the app", steps.any { it.contains("%1\$s") })
            }
        }
    }

    @Test
    fun guideSlugs() {
        assertEquals("https://dontkillmyapp.com/tecno", OemFamily.TRANSSION.guideUrl)
        assertEquals("https://dontkillmyapp.com/google", OemFamily.GOOGLE.guideUrl)
    }

    @Test
    fun statusLineFollowsTheAndroidCheck() {
        var state by mutableStateOf<Boolean?>(null)
        composeRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                VesperTheme {
                    BatteryGuidance(
                        {},
                        {},
                        family = OemFamily.GOOGLE,
                        appName = "Vesper",
                        unrestricted = state,
                    )
                }
            }
        }
        composeRule.onNodeWithText("Android already lets", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Step one is not done yet", substring = true).assertDoesNotExist()
        state = true
        composeRule
            .onNodeWithText(
                "Android already lets Vesper run without battery limits.",
                substring = true,
            ).assertExists()
        state = false
        composeRule
            .onNodeWithText(
                "Step one is not done yet: Android is still limiting Vesper",
                substring = true,
            ).assertExists()
    }

    @Test
    fun buttonsInvokeCallbacks() {
        var settings = 0
        var guide: String? = null
        composeRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                VesperTheme {
                    BatteryGuidance(
                        onOpenBatterySettings = { settings++ },
                        onOpenGuide = { guide = it },
                        family = OemFamily.SAMSUNG,
                    )
                }
            }
        }
        composeRule.onNodeWithTag(BATTERY_GUIDANCE_SETTINGS_TAG).performClick()
        composeRule.onNodeWithTag(BATTERY_GUIDANCE_GUIDE_TAG).performClick()
        assertEquals(1, settings)
        assertEquals("https://dontkillmyapp.com/samsung", guide)
    }

    @Test
    fun stepsNameTheGivenApp() {
        composeRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                VesperTheme {
                    BatteryGuidance({}, {}, family = OemFamily.XIAOMI, appName = "Vesper Kids")
                }
            }
        }
        composeRule.onNodeWithText("Keep Vesper Kids running").assertExists()
        composeRule.onNodeWithText("Open Settings, then Apps, then Manage apps, then Vesper Kids.").assertExists()
    }

    @Test
    fun screenshot() {
        composeRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) { BatteryGuidancePreview() }
        }
        composeRule.onRoot().captureRoboImage("src/test/screenshots/components/BatteryGuidance.png")
    }
}
