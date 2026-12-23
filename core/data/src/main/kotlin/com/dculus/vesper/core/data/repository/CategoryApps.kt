package com.dculus.vesper.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.dculus.vesper.core.model.AppCategory
import com.dculus.vesper.core.model.Block
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * The apps of each category on this phone: those [installed] now, and the [members] a block covers, which also keeps
 * the ones seen earlier and removed since. Neither holds an app that may never be blocked.
 */
data class CategoryApps(
    val installed: Map<AppCategory, Set<String>> = emptyMap(),
    val members: Map<AppCategory, Set<String>> = installed,
)

/** Emits now, then again whenever an app is installed or removed. */
fun interface CategoryAppsSource {
    fun observe(): Flow<CategoryApps>
}

/** Remembers which apps were ever seen in a category, so that removing one does not take it out of a block. */
interface CategoryMemory {
    /** Adds [apps] and returns everything remembered. */
    suspend fun remember(apps: Map<AppCategory, Set<String>>): Map<AppCategory, Set<String>>
}

private val seenCategoryApps = stringSetPreferencesKey("seen_category_apps")
private const val SEPARATOR = ':'

internal class DataStoreCategoryMemory
    @Inject
    constructor(
        private val store: DataStore<Preferences>,
    ) : CategoryMemory {
        override suspend fun remember(apps: Map<AppCategory, Set<String>>): Map<AppCategory, Set<String>> {
            val now = apps.flatMapTo(HashSet()) { (category, pkgs) -> pkgs.map { "${category.name}$SEPARATOR$it" } }
            var seen = store.data.first()[seenCategoryApps].orEmpty()
            // Nothing is written when there is nothing new.
            if (!seen.containsAll(now)) {
                val saved = store.edit { it[seenCategoryApps] = it[seenCategoryApps].orEmpty() + now }
                seen = saved[seenCategoryApps].orEmpty()
            }
            return AppCategory.entries.associateWith { category ->
                val prefix = "${category.name}$SEPARATOR"
                seen.filter { it.startsWith(prefix) }.mapTo(linkedSetOf()) { it.removePrefix(prefix) }
            }
        }
    }

/** [Block.categoryApps] as [apps] has them now. */
fun Block.resolvedWith(apps: CategoryApps): Block =
    if (categories.isEmpty()) {
        this
    } else {
        copy(categoryApps = categories.flatMapTo(linkedSetOf()) { apps.members[it].orEmpty() })
    }

private fun List<Block>.usesCategories() = any { it.categories.isNotEmpty() }

/**
 * The one place categories become packages: every reader of the blocks gets them filled in. [source] is only watched
 * while some block has a category.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun Flow<List<Block>>.withCategoryApps(source: CategoryAppsSource): Flow<List<Block>> =
    channelFlow {
        val blocks = stateIn(this)
        blocks
            .map { it.usesCategories() }
            .distinctUntilChanged()
            .flatMapLatest { needed ->
                if (needed) {
                    combine(blocks, source.observe()) { list, apps -> list.map { it.resolvedWith(apps) } }
                } else {
                    // A list that just got its first category waits for the apps rather than show up without them.
                    blocks.filter { !it.usesCategories() }
                }
            }.collect { send(it) }
    }.distinctUntilChanged()
