package com.dculus.vesper.navigation

import android.content.Intent
import androidx.core.net.toUri
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PairingLinkTest {
    private fun view(link: String) = Intent(Intent.ACTION_VIEW, link.toUri())

    @Test
    fun `reads the web link and the app link`() {
        assertEquals("K7QM2XPD", view("https://vesper.dculus.com/l#K7QM2XPD").linkToken())
        assertEquals("K7QM2XPD", view("https://vesper.dculus.com/l#k7qm-2xpd").linkToken())
        assertEquals("K7QM2XPD", view("vesper://link?t=K7QM2XPD").linkToken())
    }

    @Test
    fun `ignores other links, other actions and replays from recents`() {
        assertNull(view("https://vesper.dculus.com/l").linkToken())
        assertNull(view("https://vesper.dculus.com/l#nope").linkToken())
        assertNull(view("https://example.com/l#K7QM2XPD").linkToken())
        assertNull(view("vesper://link?t=K7QM2XPD&x=1").linkToken())
        assertNull(Intent(Intent.ACTION_MAIN).linkToken())
        assertNull((null as Intent?).linkToken())
        val replay = view("vesper://link?t=K7QM2XPD").addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        assertNull(replay.linkToken())
    }
}
