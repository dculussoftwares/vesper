package com.dculus.vesper.core.blocking.permissions

import android.content.ActivityNotFoundException
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OemAutostartTest {
    @Test fun appliesToTheKnownMakersInAnyCase() {
        for (maker in listOf(
            "Xiaomi",
            "REDMI",
            "poco",
            "OPPO",
            "realme",
            "vivo",
            "iQOO",
            "HUAWEI",
            "HONOR",
            "samsung",
            "OnePlus",
            "asus",
            "TECNO",
            "Infinix",
            "itel",
        )) {
            assertTrue(OemAutostart.appliesTo(maker), maker)
        }
    }

    @Test fun otherMakersHaveNoCard() {
        assertFalse(OemAutostart.appliesTo("Google"))
        assertFalse(OemAutostart.appliesTo("Motorola"))
        assertFalse(OemAutostart.appliesTo(null))
        assertEquals(emptyList(), OemAutostart.intentsFor("Google"))
    }

    @Test fun transsionOpensPhoneMastersAutostart() {
        val intent = OemAutostart.intentsFor("Tecno").single()
        assertEquals(
            "com.transsion.phonemaster/com.cyin.himgr.autostart.AutoStartActivity",
            intent.component?.flattenToShortString(),
        )
    }

    @Test fun oppoTriesItsThreeScreensInOrder() {
        val classes = OemAutostart.intentsFor("realme").map { it.component?.flattenToShortString() }
        assertEquals(
            listOf(
                "com.coloros.safecenter/.permission.startup.StartupAppListActivity",
                "com.coloros.safecenter/.startupapp.StartupAppListActivity",
                "com.oppo.safe/.permission.startup.StartupAppListActivity",
            ),
            classes,
        )
    }

    @Test fun xiaomiOpensAnExplicitComponentInANewTask() {
        val intent = OemAutostart.intentsFor("Xiaomi").single()
        assertEquals("com.miui.securitycenter", intent.component?.packageName)
        assertTrue(intent.flags and android.content.Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test fun usesTheFirstScreenThatOpens() {
        val tried = mutableListOf<String>()
        val opened =
            OemAutostart.open("vivo") {
                tried += it.component!!.packageName
                if (tried.size == 1) throw ActivityNotFoundException()
            }
        assertTrue(opened)
        assertEquals(listOf("com.vivo.permissionmanager", "com.iqoo.secure"), tried)
    }

    @Test fun reportsFailureWhenEveryScreenIsMissingOrRefused() {
        var n = 0
        val opened =
            OemAutostart.open("huawei") {
                if (n++ == 0) throw SecurityException("not exported") else throw ActivityNotFoundException()
            }
        assertFalse(opened)
        assertEquals(2, n)
    }

    @Test fun anUnknownMakerOpensNothing() =
        assertFalse(
            OemAutostart.open("Google") {
                throw IllegalStateException("must not start")
            },
        )
}
