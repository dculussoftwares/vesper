package com.dculus.vesper.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AppCategoryTest {
    @Test
    fun `the built-in map wins over what an app declares`() {
        assertEquals(AppCategory.SOCIAL, appCategory("com.instagram.android", null))
        assertEquals(AppCategory.VIDEO, appCategory("com.google.android.youtube", AppCategory.SOCIAL))
        assertEquals(AppCategory.GAMES, appCategory("com.roblox.client", null))
    }

    @Test
    fun `other apps have what they declare, or nothing`() {
        assertEquals(AppCategory.GAMES, appCategory("com.example.puzzle", AppCategory.GAMES))
        assertNull(appCategory("com.example.notes", null))
    }
}
