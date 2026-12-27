package com.dculus.vesper.core.update

import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RequiredUpdateTest {
    private val available =
        UpdateSnapshot(
            updateAvailable = true,
            flexibleAllowed = true,
            downloading = false,
            downloaded = false,
            availableVersionCode = 30,
            immediateAllowed = true,
        )

    @Test fun `an old version with an update is gated`() = assertTrue(updateRequired(10, 20, available))

    @Test fun `the minimum itself is not gated`() = assertFalse(updateRequired(20, 20, available))

    @Test fun `no minimum means no gate`() = assertFalse(updateRequired(10, null, available))

    @Test fun `no answer from Play means no gate`() = assertFalse(updateRequired(10, 20, null))

    @Test fun `a minimum Play cannot deliver means no gate`() = assertFalse(updateRequired(10, 31, available))

    @Test fun `no update on Play means no gate`() =
        assertFalse(updateRequired(10, 20, available.copy(updateAvailable = false)))

    @Test fun `immediate not allowed means no gate`() =
        assertFalse(updateRequired(10, 20, available.copy(immediateAllowed = false)))

    @Test fun `an unfinished immediate update stays gated`() =
        assertTrue(updateRequired(10, 20, available.copy(updateAvailable = false, immediateInProgress = true)))

    @Test fun `a downloaded update stays gated until installed`() =
        assertTrue(updateRequired(10, 20, available.copy(updateAvailable = false, downloaded = true)))
}
