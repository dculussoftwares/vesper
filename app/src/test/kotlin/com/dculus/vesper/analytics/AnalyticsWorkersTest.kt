package com.dculus.vesper.analytics

import androidx.work.ListenableWorker
import com.dculus.vesper.widget.WidgetRefreshWorker
import org.junit.Test
import kotlin.test.assertTrue

class AnalyticsWorkersTest {
    /**
     * `@HiltWorker` does nothing by itself: without `ksp(libs.androidx.hilt.compiler)` in this module the app builds
     * and starts, but WorkManager cannot create the workers and no event is ever sent.
     */
    @Test
    fun `hilt can create every worker of the app`() {
        val workers: List<Class<out ListenableWorker>> =
            listOf(
                AnalyticsUploadWorker::class.java,
                DailySummaryWorker::class.java,
                WidgetRefreshWorker::class.java,
            )
        workers.forEach { worker ->
            val module = runCatching { Class.forName("${worker.name}_HiltModule") }
            assertTrue(module.isSuccess, "no Hilt module for ${worker.name}")
        }
    }
}
