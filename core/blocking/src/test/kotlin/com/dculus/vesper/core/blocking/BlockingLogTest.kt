package com.dculus.vesper.core.blocking

import android.content.Context
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import kotlin.test.assertFalse

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BlockingLogTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun `the log an earlier version left in external storage is deleted`() {
        val dir = File(context.getExternalFilesDir(null), "logs").apply { mkdirs() }
        File(dir, "blocking.log").writeText("com.example.app\n")

        BlockingLog.deleteExternalLog(context)

        assertFalse(dir.exists())
    }
}
