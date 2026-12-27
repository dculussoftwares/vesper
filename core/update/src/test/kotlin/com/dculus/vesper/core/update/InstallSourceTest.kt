package com.dculus.vesper.core.update

import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34])
class InstallSourceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Suppress("DEPRECATION")
    private fun installedBy(installer: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            shadowOf(context.packageManager).setInstallSourceInfo(context.packageName, installer, installer)
        } else {
            context.packageManager.setInstallerPackageName(context.packageName, installer)
        }
    }

    @Test fun `a Play install is recognised`() {
        installedBy("com.android.vending")
        assertTrue(context.isInstalledFromPlay())
    }

    @Test fun `a sideload is not`() = assertFalse(context.isInstalledFromPlay())
}
