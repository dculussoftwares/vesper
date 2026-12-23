package com.dculus.vesper.core.blocking.engine

import app.cash.turbine.test
import com.dculus.vesper.core.data.repository.CategoryMemory
import com.dculus.vesper.core.model.AppCategory
import com.dculus.vesper.core.model.AppInfo
import com.dculus.vesper.core.usage.InstalledAppsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals

class InstalledCategoryAppsTest {
    private val apps = MutableStateFlow(emptyList<AppInfo>())
    private val seen = mutableMapOf<AppCategory, Set<String>>()
    private val source =
        InstalledCategoryApps(
            object : InstalledAppsRepository {
                override fun observeLaunchableApps(): Flow<List<AppInfo>> = apps
            },
            { setOf("dialer", "launcher") },
            object : CategoryMemory {
                override suspend fun remember(apps: Map<AppCategory, Set<String>>): Map<AppCategory, Set<String>> {
                    apps.forEach { (category, pkgs) -> seen[category] = seen[category].orEmpty() + pkgs }
                    return seen.toMap()
                }
            },
        )

    private fun social(pkg: String) = AppInfo(pkg, pkg, AppCategory.SOCIAL)

    @Test
    fun `apps that may never be blocked are left out, removed ones stay members`() =
        runTest {
            apps.value = listOf(social("chat"), social("dialer"), social("launcher"), AppInfo("notes", "Notes"))
            source.observe().test {
                val first = awaitItem()
                assertEquals(mapOf(AppCategory.SOCIAL to setOf("chat")), first.installed)
                assertEquals(setOf("chat"), first.members[AppCategory.SOCIAL])

                apps.value = listOf(social("other"))
                val second = awaitItem()
                assertEquals(setOf("other"), second.installed[AppCategory.SOCIAL])
                assertEquals(setOf("chat", "other"), second.members[AppCategory.SOCIAL])
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `an app that became the default messaging app is no longer a member`() =
        runTest {
            seen[AppCategory.SOCIAL] = setOf("dialer")
            apps.value = listOf(social("chat"))
            source.observe().test {
                assertEquals(setOf("chat"), awaitItem().members[AppCategory.SOCIAL])
                cancelAndIgnoreRemainingEvents()
            }
        }
}
