import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

/** Which app a manifest belongs to: the rules differ between the phone app and the Kids app. */
enum class AppRole { APP, KIDS }

/**
 * Pure checks on a merged AndroidManifest.xml and the accessibility-service configs. Returns human-readable
 * violations (empty = compliant). Mirrors `docs/play/COMPLIANCE.md`; the Gradle task `verifyManifests` runs it in CI.
 */
object ManifestAudit {
    const val EXPECTED_TARGET_SDK = 36
    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

    val FORBIDDEN_PERMISSIONS =
        setOf(
            "android.permission.QUERY_ALL_PACKAGES",
            "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
        )

    // Typed FGS permissions only: the bare FOREGROUND_SERVICE one is injected by Firebase/Play services libraries.
    private const val FGS_TYPED_PERMISSION_PREFIX = "android.permission.FOREGROUND_SERVICE_"
    private const val MONITORING_SERVICE = "com.dculus.vesper.kids.monitoring.MonitoringService"
    private val MONITORING_SERVICE_NAMES = setOf(MONITORING_SERVICE, ".monitoring.MonitoringService")
    private const val BLOCKING_SERVICE = "com.dculus.vesper.core.blocking.standard.BlockingService"
    private const val FGS_SPECIAL_USE = "android.permission.FOREGROUND_SERVICE_SPECIAL_USE"
    private const val FGS_SUBTYPE_PROPERTY = "android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
    private const val BIND_TILE = "android.permission.BIND_QUICK_SETTINGS_TILE"
    private const val APPWIDGET_UPDATE = "android.appwidget.action.APPWIDGET_UPDATE"
    private const val PUSH_AUTO_INIT = "firebase_messaging_auto_init_enabled"
    private const val AI_SDK_REGISTRAR = "com.google.firebase.ai.FirebaseAIRegistrar"

    fun auditManifest(
        xml: String,
        role: AppRole,
    ): List<String> {
        val root = parse(xml)
        val violations = mutableListOf<String>()
        val permissions = root.names("uses-permission") + root.names("uses-permission-sdk-23")
        FORBIDDEN_PERMISSIONS.filter { it in permissions }.forEach { violations += "forbidden permission $it" }

        // AI is off in both apps: Gemini's terms exclude under-18s. The SDK registers itself in the merged manifest.
        if (AI_SDK_REGISTRAR in xml) violations += "the Firebase AI SDK must not be included"

        val application = root.children("application").firstOrNull()
        val services = application?.children("service").orEmpty()
        val fgsServices = services.filter { it.attr("foregroundServiceType") != null }
        val monitoringElement =
            application?.children("meta-data")?.firstOrNull { it.attr("name") == "isMonitoringTool" }
        val monitoringFlag = monitoringElement?.attr("value")

        // Otherwise Firebase registers the phone for push on first start, before anyone has signed in.
        val pushAutoInit = application?.children("meta-data")?.firstOrNull { it.attr("name") == PUSH_AUTO_INIT }
        if (pushAutoInit?.attr("value") != "false") violations += "$PUSH_AUTO_INIT must be false"

        when (role) {
            AppRole.APP -> {
                violations += auditAppForeground(fgsServices, permissions)
                if (monitoringElement != null) violations += ":app must not carry isMonitoringTool"
            }

            AppRole.KIDS -> {
                violations += auditNoHomeScreenSurfaces(application, services)
                if (monitoringFlag != "child_monitoring") {
                    violations += ":kids must declare isMonitoringTool=child_monitoring"
                }
                val specialUse =
                    fgsServices.filter {
                        "specialUse" in it.attr("foregroundServiceType").orEmpty() &&
                            it.attr("name") in MONITORING_SERVICE_NAMES
                    }
                if (specialUse.isEmpty()) {
                    violations +=
                        ":kids needs $MONITORING_SERVICE declared with foregroundServiceType=specialUse"
                }
                specialUse
                    .filter { service ->
                        service.children("property").none { it.isSubtype() }
                    }.forEach { violations += "${it.attr("name")} lacks the $FGS_SUBTYPE_PROPERTY property" }
                if (FGS_SPECIAL_USE !in permissions) violations += ":kids must request $FGS_SPECIAL_USE"
            }
        }
        return violations
    }

    /** The home screen widget and the Quick Settings tile belong to Vesper: a child's phone gets neither. */
    private fun auditNoHomeScreenSurfaces(
        application: Element?,
        services: List<Element>,
    ): List<String> {
        val violations = mutableListOf<String>()
        if (services.any { it.attr("permission") == BIND_TILE }) violations += ":kids must declare no tile service"
        val receivers = application?.children("receiver").orEmpty()
        val hasWidget =
            receivers.any { receiver ->
                receiver.children("intent-filter").any { APPWIDGET_UPDATE in it.names("action") }
            }
        if (hasWidget) violations += ":kids must declare no home screen widget"
        return violations
    }

    /** The phone app may declare exactly one foreground service: the standard engine's `specialUse` one. */
    private fun auditAppForeground(
        fgsServices: List<Element>,
        permissions: Set<String>,
    ): List<String> {
        val violations = mutableListOf<String>()
        fgsServices
            .filterNot { it.attr("name") == BLOCKING_SERVICE }
            .forEach { violations += ":app must declare no foreground service other than $BLOCKING_SERVICE" }
        fgsServices
            .filter { it.attr("name") == BLOCKING_SERVICE }
            .forEach { service ->
                if (service.attr("foregroundServiceType") != "specialUse") {
                    violations += "$BLOCKING_SERVICE must use foregroundServiceType=specialUse"
                }
                if (service.children("property").none { it.isSubtype() }) {
                    violations += "$BLOCKING_SERVICE lacks the $FGS_SUBTYPE_PROPERTY property"
                }
                if (FGS_SPECIAL_USE !in permissions) violations += ":app must request $FGS_SPECIAL_USE"
            }
        permissions
            .filter { it.startsWith(FGS_TYPED_PERMISSION_PREFIX) && it != FGS_SPECIAL_USE }
            .forEach { violations += ":app must not request $it" }
        return violations
    }

    /** Accessibility-service XML configs must never set `isAccessibilityTool` (Play policy). */
    fun auditAccessibilityConfig(xml: String): List<String> {
        val root = parse(xml)
        return if (root.attr("isAccessibilityTool") != null) {
            listOf("accessibility-service config sets isAccessibilityTool")
        } else {
            emptyList()
        }
    }

    fun auditTargetSdk(targetSdk: Int?): List<String> =
        if (targetSdk == EXPECTED_TARGET_SDK) {
            emptyList()
        } else {
            listOf("targetSdk is $targetSdk, expected $EXPECTED_TARGET_SDK")
        }

    private fun parse(xml: String): Element {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        return factory.newDocumentBuilder().parse(InputSource(StringReader(xml))).documentElement
    }

    private fun Element.isSubtype(): Boolean = attr("name") == FGS_SUBTYPE_PROPERTY && !attr("value").isNullOrBlank()

    private fun Element.attr(name: String): String? =
        getAttributeNS(ANDROID_NS, name).takeIf { hasAttributeNS(ANDROID_NS, name) }

    private fun Element.children(tag: String): List<Element> =
        (0 until childNodes.length)
            .map { childNodes.item(it) }
            .filterIsInstance<Element>()
            .filter { it.tagName == tag }

    private fun Element.names(tag: String): Set<String> = children(tag).mapNotNull { it.attr("name") }.toSet()
}
