package com.dculus.vesper.widget

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.dculus.vesper.core.blocking.engine.AppUsageProvider
import com.dculus.vesper.core.model.AppInfo
import com.dculus.vesper.core.testing.FakeBlockRepository
import com.dculus.vesper.core.testing.FakeBreakRepository
import com.dculus.vesper.core.testing.FakeSettingsRepository
import com.dculus.vesper.core.usage.InstalledAppsRepository
import com.dculus.vesper.core.usage.UsageAccess
import com.dculus.vesper.core.usage.UsageRepository
import dagger.Lazy
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class WidgetUpdaterTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val breaks = FakeBreakRepository(Clock.systemUTC())
    private val host =
        object : WidgetHost {
            var placed = false
            var redraws = 0

            override fun isPlaced() = placed

            override suspend fun redraw() {
                redraws++
            }
        }
    private val loader =
        WidgetStateLoader(
            mockk<UsageRepository>(),
            object : UsageAccess {
                override fun isGranted() = false

                override fun settingsIntent() = android.content.Intent()
            },
            mockk<AppUsageProvider>(),
            FakeBlockRepository(),
            breaks,
            FakeSettingsRepository(),
            object : InstalledAppsRepository {
                override fun observeLaunchableApps() = flowOf(emptyList<AppInfo>())
            },
            Clock.systemUTC(),
        )

    private val workManager by lazy { WorkManager.getInstance(context) }
    private val updater by lazy {
        WidgetUpdater(
            host,
            loader,
            FakeBlockRepository(),
            breaks,
            FakeSettingsRepository(),
            Lazy { workManager },
            Clock.systemUTC(),
        )
    }

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().build())
    }

    private fun pending(name: String) =
        workManager.getWorkInfosForUniqueWork(name).get().count { it.state == WorkInfo.State.ENQUEUED }

    @Test
    fun `does nothing while no widget is placed`() =
        runTest {
            breaks.start(30)

            updater.refresh()

            assertEquals(0, host.redraws)
            assertNull(loader.state.value)
            assertEquals(0, pending(WidgetUpdater.PERIODIC_WORK))
            assertEquals(0, pending(WidgetUpdater.BREAK_END_WORK))
        }

    @Test
    fun `refreshes a placed widget and again when the break ends`() =
        runTest {
            host.placed = true
            breaks.start(30)

            updater.refresh()

            assertEquals(1, host.redraws)
            assertNotNull(loader.state.value?.breakEndsAt)
            assertEquals(1, pending(WidgetUpdater.PERIODIC_WORK))
            assertEquals(1, pending(WidgetUpdater.BREAK_END_WORK))

            updater.cancel()

            assertEquals(0, pending(WidgetUpdater.PERIODIC_WORK))
            assertEquals(0, pending(WidgetUpdater.BREAK_END_WORK))
        }
}
