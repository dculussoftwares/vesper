package com.dculus.vesper.core.update

import org.junit.Test
import kotlin.test.assertEquals

class UpdateStateTest {
    private val available =
        UpdateSnapshot(
            updateAvailable = true,
            flexibleAllowed = true,
            downloading = false,
            downloaded = false,
            availableVersionCode = 20,
        )

    @Test fun `offers an available update`() = assertEquals(UpdateUi.AVAILABLE, updateUi(available, null))

    @Test fun `no update means no sheet`() =
        assertEquals(UpdateUi.NONE, updateUi(available.copy(updateAvailable = false), null))

    @Test fun `flexible not allowed means no sheet`() =
        assertEquals(UpdateUi.NONE, updateUi(available.copy(flexibleAllowed = false), null))

    @Test fun `a declined version is not offered again`() = assertEquals(UpdateUi.NONE, updateUi(available, 20))

    @Test fun `a newer version after a decline is offered`() =
        assertEquals(UpdateUi.AVAILABLE, updateUi(available.copy(availableVersionCode = 21), 20))

    @Test fun `a downloaded update asks for restart even when declined`() =
        assertEquals(UpdateUi.DOWNLOADED, updateUi(available.copy(downloaded = true), 20))

    @Test fun `a running download shows no sheet offer`() =
        assertEquals(UpdateUi.DOWNLOADING, updateUi(available.copy(downloading = true), null))
}
