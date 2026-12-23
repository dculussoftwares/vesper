package com.dculus.vesper.core.ui.components

import com.dculus.vesper.core.model.AppCategory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CategoryLabelsTest {
    private val resources = RuntimeEnvironment.getApplication().resources

    private fun text(
        vararg categories: AppCategory,
        others: Int = 0,
    ) = categoryAppsText(resources, categories.toSet(), others)

    @Test
    fun oneCategoryIsNamed() {
        assertEquals("Social apps", text(AppCategory.SOCIAL))
    }

    @Test
    fun twoCategoriesAreBothNamedInTheirFixedOrder() {
        assertEquals("Social apps and Game apps", text(AppCategory.GAMES, AppCategory.SOCIAL))
    }

    @Test
    fun otherAppsAndCategoriesAreCounted() {
        assertEquals("Social apps and 2 more", text(AppCategory.SOCIAL, others = 2))
        assertEquals("Game apps and 1 more", text(AppCategory.GAMES, others = 1))
        assertEquals("Social apps and 2 more", text(*AppCategory.entries.toTypedArray()))
    }
}
