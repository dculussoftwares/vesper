import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ManifestAuditTest {
    private fun manifest(
        permissions: List<String> = emptyList(),
        application: String = "",
    ) = """
        <manifest xmlns:android="http://schemas.android.com/apk/res/android">
        ${permissions.joinToString("\n") { """<uses-permission android:name="$it"/>""" }}
        <application>$application</application>
        </manifest>
        """.trimIndent()

    private val kidsApplication =
        """
        <meta-data android:name="isMonitoringTool" android:value="child_monitoring"/>
        <service android:name=".monitoring.MonitoringService" android:foregroundServiceType="specialUse">
          <property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" android:value="parental"/>
        </service>
        """.trimIndent()
    private val kidsPermissions = listOf("android.permission.FOREGROUND_SERVICE_SPECIAL_USE")

    /** :app has a child-phone mode: the monitoring flag and service are part of a compliant baseline. */
    private fun appManifest(
        permissions: List<String> = emptyList(),
        application: String = "",
    ) = manifest(kidsPermissions + permissions, kidsApplication + application)

    @Test
    fun `compliant app and kids manifests pass`() {
        assertEquals(emptyList<String>(), ManifestAudit.auditManifest(appManifest(), AppRole.APP))
        assertEquals(
            emptyList<String>(),
            ManifestAudit.auditManifest(manifest(kidsPermissions, kidsApplication), AppRole.KIDS),
        )
    }

    @Test
    fun `the AI SDK fails the audit of both apps`() {
        val registrar =
            """<service android:name="com.google.firebase.components.ComponentDiscoveryService">
               <meta-data android:name="com.google.firebase.components:com.google.firebase.ai.FirebaseAIRegistrar"
                   android:value="com.google.firebase.components.ComponentRegistrar"/></service>"""
        val kids = ManifestAudit.auditManifest(manifest(kidsPermissions, kidsApplication + registrar), AppRole.KIDS)
        assertTrue(kids.single().contains("AI SDK"))
        val app = ManifestAudit.auditManifest(appManifest(application = registrar), AppRole.APP)
        assertTrue(app.single().contains("AI SDK"))
    }

    @Test
    fun `QUERY_ALL_PACKAGES fails the audit`() {
        val v = ManifestAudit.auditManifest(appManifest(listOf("android.permission.QUERY_ALL_PACKAGES")), AppRole.APP)
        assertTrue(v.single().contains("QUERY_ALL_PACKAGES"))
    }

    @Test
    fun `battery optimisation exemption fails the audit`() {
        val m = manifest(kidsPermissions + "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS", kidsApplication)
        assertTrue(ManifestAudit.auditManifest(m, AppRole.KIDS).single().contains("BATTERY"))
    }

    private val blockingService =
        """
        <service android:name="com.dculus.vesper.core.blocking.standard.BlockingService"
            android:foregroundServiceType="specialUse">
          <property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" android:value="@string/use_case"/>
        </service>
        """.trimIndent()
    private val specialUse = "android.permission.FOREGROUND_SERVICE_SPECIAL_USE"

    @Test
    fun `app may declare only the blocking service as specialUse`() {
        assertEquals(
            emptyList<String>(),
            ManifestAudit.auditManifest(appManifest(application = blockingService), AppRole.APP),
        )
    }

    @Test
    fun `blocking service must be specialUse with a subtype`() {
        val dataSync = blockingService.replace("specialUse", "dataSync")
        assertTrue(
            ManifestAudit.auditManifest(appManifest(application = dataSync), AppRole.APP).any { "specialUse" in it },
        )
        val noProperty =
            """<service android:name="com.dculus.vesper.core.blocking.standard.BlockingService" android:foregroundServiceType="specialUse"/>"""
        assertTrue(
            ManifestAudit.auditManifest(appManifest(application = noProperty), AppRole.APP).any {
                "PROPERTY_SPECIAL_USE" in
                    it
            },
        )
    }

    @Test
    fun `another foreground service next to the blocking service fails`() {
        val other = """<service android:name=".Other" android:foregroundServiceType="specialUse"/>"""
        val v = ManifestAudit.auditManifest(appManifest(application = blockingService + other), AppRole.APP)
        assertEquals(1, v.size)
        assertTrue(".Other" !in v.single() && "other than" in v.single())
    }

    @Test
    fun `app with a foreground service or permission fails`() {
        val svc = """<service android:name=".S" android:foregroundServiceType="dataSync"/>"""
        assertEquals(1, ManifestAudit.auditManifest(appManifest(application = svc), AppRole.APP).size)
        val perm = appManifest(listOf("android.permission.FOREGROUND_SERVICE_DATA_SYNC"))
        assertEquals(1, ManifestAudit.auditManifest(perm, AppRole.APP).size)
        // The untyped permission is merged in by library SDKs and is not a foreground service by itself.
        val bare = appManifest(listOf("android.permission.FOREGROUND_SERVICE"))
        assertTrue(ManifestAudit.auditManifest(bare, AppRole.APP).isEmpty())
    }

    @Test
    fun `kids without the monitoring flag or the specialUse property fails`() {
        assertTrue(ManifestAudit.auditManifest(manifest(kidsPermissions), AppRole.KIDS).size >= 2)
        val noProperty =
            """<service android:name=".monitoring.MonitoringService"
                android:foregroundServiceType="specialUse"/>"""
        val flag = """<meta-data android:name="isMonitoringTool" android:value="child_monitoring"/>"""
        val v = ManifestAudit.auditManifest(manifest(kidsPermissions, flag + noProperty), AppRole.KIDS)
        assertTrue(v.single().contains("PROPERTY_SPECIAL_USE_FGS_SUBTYPE"))
    }

    @Test
    fun `another service cannot stand in for MonitoringService`() {
        val other = kidsApplication.replace(".monitoring.MonitoringService", ".monitoring.FakeMonitoringService")
        val v = ManifestAudit.auditManifest(manifest(kidsPermissions, other), AppRole.KIDS)
        assertTrue(v.single().contains("MonitoringService"))
    }

    @Test
    fun `app without the monitoring flag or service fails`() {
        val v = ManifestAudit.auditManifest(manifest(), AppRole.APP)
        assertTrue(v.any { "isMonitoringTool" in it })
        assertTrue(v.any { "MonitoringService" in it })
    }

    @Test
    fun `isAccessibilityTool in a service config fails`() {
        val ns = "http://schemas.android.com/apk/res/android"
        val ok = """<accessibility-service xmlns:android="$ns" android:canRetrieveWindowContent="false"/>"""
        val bad = """<accessibility-service xmlns:android="$ns" android:isAccessibilityTool="true"/>"""
        assertTrue(ManifestAudit.auditAccessibilityConfig(ok).isEmpty())
        assertEquals(1, ManifestAudit.auditAccessibilityConfig(bad).size)
    }

    @Test
    fun `targetSdk must be 36`() {
        assertTrue(ManifestAudit.auditTargetSdk(36).isEmpty())
        assertEquals(1, ManifestAudit.auditTargetSdk(35).size)
        assertEquals(1, ManifestAudit.auditTargetSdk(null).size)
    }
}
