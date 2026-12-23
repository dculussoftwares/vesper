package com.dculus.vesper.core.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.dculus.vesper.core.model.AppCategory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertEquals

class CategoryMemoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @After
    fun stop() = scope.cancel()

    @Test
    fun `an app that was removed is still remembered`() =
        runBlocking {
            val file = File(folder.root, "test.preferences_pb")
            val memory = DataStoreCategoryMemory(PreferenceDataStoreFactory.create(scope = scope) { file })

            memory.remember(mapOf(AppCategory.GAMES to setOf("a", "b")))
            val after = memory.remember(mapOf(AppCategory.GAMES to setOf("b"), AppCategory.SOCIAL to setOf("c")))

            assertEquals(setOf("a", "b"), after[AppCategory.GAMES])
            assertEquals(setOf("c"), after[AppCategory.SOCIAL])
            assertEquals(emptySet(), after[AppCategory.VIDEO])
        }
}
