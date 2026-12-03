package com.dculus.vesper.feature.onboarding

import com.dculus.vesper.core.model.Permissions
import org.junit.Test
import kotlin.test.assertEquals

class NewlyGrantedTest {
    private val none = Permissions(usage = false, accessibility = false, overlay = false, notifications = false)

    @Test
    fun `lists only what turned on`() {
        val all =
            Permissions(
                usage = true,
                accessibility = true,
                overlay = true,
                notifications = true,
                batteryUnrestricted = true,
            )
        assertEquals(listOf("usage", "accessibility", "overlay", "notifications", "battery"), newlyGranted(none, all))
        assertEquals(emptyList(), newlyGranted(all, none))
        assertEquals(listOf("overlay"), newlyGranted(none.copy(usage = true), none.copy(usage = true, overlay = true)))
    }
}
