package com.dculus.vesper.feature.block

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSearchTest {
    @Test
    fun `blank query matches every app`() {
        assertTrue(matchesSearch("Instagram", ""))
        assertTrue(matchesSearch("Instagram", "   "))
    }

    @Test
    fun `match ignores case and surrounding spaces and finds the middle of a name`() {
        assertTrue(matchesSearch("YouTube Music", " tube m "))
        assertTrue(matchesSearch("Instagram", "GRAM"))
    }

    @Test
    fun `an unrelated query does not match`() {
        assertFalse(matchesSearch("Instagram", "tiktok"))
    }
}
