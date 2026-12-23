package com.dculus.vesper.core.data.repository

import app.cash.turbine.test
import com.dculus.vesper.core.data.db.CycleStateEntity
import com.dculus.vesper.core.model.AppCategory
import com.dculus.vesper.core.model.Block
import com.dculus.vesper.core.model.BlockSource
import com.dculus.vesper.core.model.BlockTarget
import com.dculus.vesper.core.model.BlockType
import com.dculus.vesper.core.model.CycleScope
import com.dculus.vesper.core.model.DaysOfWeek
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CategoryAppsTest {
    private val holder = InMemoryDb()
    private val apps = MutableStateFlow(games("game.one"))
    private var watched = 0
    private val repository =
        RoomBlockRepository(holder.db.blockDao()) {
            watched++
            apps
        }

    @After
    fun close() = holder.db.close()

    private fun games(vararg pkgs: String) = CategoryApps(mapOf(AppCategory.GAMES to pkgs.toSet()))

    private fun block(categories: Set<AppCategory> = setOf(AppCategory.GAMES)) =
        Block(
            id = "b",
            target = BlockTarget.ThisPhone,
            type = BlockType.CYCLE,
            name = "n",
            apps = setOf("chosen"),
            limitMins = null,
            period = null,
            useMins = 10,
            restMins = 30,
            range = null,
            durationMins = null,
            startedAt = null,
            days = DaysOfWeek.ALL,
            enabled = true,
            createdAt = Instant.EPOCH,
            source = BlockSource.MANUAL,
            cycleScope = CycleScope.PER_APP,
            categories = categories,
        )

    private suspend fun rest(pkg: String) =
        holder.db.cycleStateDao().upsert(CycleStateEntity("b", pkg, 0, Instant.EPOCH, Instant.EPOCH))

    private suspend fun resting(pkg: String) = holder.db.cycleStateDao().get("b", pkg) != null

    @Test
    fun `a block without categories never looks at the installed apps`() =
        runBlocking {
            repository.upsert(block(categories = emptySet()))
            assertEquals(setOf("chosen"), repository.get("b")?.allApps)
            assertEquals(0, watched)
        }

    @Test
    fun `categories are stored and become packages when read, following installs`() =
        runBlocking {
            repository.upsert(block())
            repository.observeByTarget(BlockTarget.ThisPhone).test {
                val first = awaitItem().single()
                assertEquals(setOf(AppCategory.GAMES), first.categories)
                assertEquals(setOf("chosen"), first.apps)
                assertEquals(setOf("chosen", "game.one"), first.allApps)

                apps.value = games("game.one", "game.two")
                assertEquals(setOf("chosen", "game.one", "game.two"), awaitItem().single().allApps)
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(
                1,
                holder.db
                    .blockDao()
                    .observe("b")
                    .first()
                    ?.apps
                    ?.size,
            )
        }

    @Test
    fun `saving keeps the rest of a category app and drops it with its category`() =
        runBlocking {
            repository.upsert(block())
            rest("game.one")
            rest("chosen")

            repository.upsert(block().copy(name = "renamed"))
            assertEquals(true, resting("game.one"))

            repository.upsert(block(categories = emptySet()))
            assertEquals(false, resting("game.one"))
            assertEquals(true, resting("chosen"))
        }
}
