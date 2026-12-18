package com.dculus.vesper.core.sync

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AuthAccountProfileTest {
    @Test
    fun `first name is the first word of the display name`() {
        assertEquals("Asha", firstNameOf("  Asha  Rao "))
        assertNull(firstNameOf(null))
        assertNull(firstNameOf("   "))
    }

    @Test
    fun `nobody signed in has no name`() =
        runBlocking {
            assertNull(AuthAccountProfileRepository(FakeAuthRepository()).observeFirstName().first())
        }
}
