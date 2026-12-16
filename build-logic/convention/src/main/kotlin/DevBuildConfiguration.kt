import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies

/** Environment variables that carry the Dev signing key (see docs/DEV_BUILDS.md). Never committed. */
private const val ENV_DEV_KEYSTORE = "VESPER_DEV_KEYSTORE_FILE"
private const val ENV_DEV_PASSWORD = "VESPER_DEV_KEYSTORE_PASSWORD"
private const val DEV_KEY_ALIAS = "dev"

/**
 * With `-Pvesper.dev=true` the debug build of `:app` and `:kids` becomes a separate "Dev" app that installs beside
 * the Play one: package suffix `.dev`, its own name and signing key, `-Pvesper.dev.code` as versionCode, and the
 * Firebase App Distribution SDK to offer newer builds. Without the property nothing changes.
 */
internal fun Project.configureDevBuild() {
    if (providers.gradleProperty("vesper.dev").orNull != "true") return

    val code =
        providers
            .gradleProperty("vesper.dev.code")
            .map(String::toInt)
            .getOrElse(1)
    val keystore = providers.environmentVariable(ENV_DEV_KEYSTORE).orNull?.takeIf { it.isNotBlank() }

    extensions.configure<ApplicationExtension> {
        defaultConfig.versionCode = code
        buildTypes.getByName("debug") {
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev.$code"
        }
        sourceSets.getByName("debug") {
            manifest.srcFile(rootProject.file("dev/AndroidManifest.xml"))
            kotlin.directories.add(rootProject.file("dev/kotlin").path)
            res.directories.add("src/dev/res")
        }
        if (keystore != null) {
            signingConfigs.getByName("debug") {
                storeFile = file(keystore)
                // Nullable on purpose: other Gradle commands must run without it; signing checks it below.
                storePassword = providers.environmentVariable(ENV_DEV_PASSWORD).orNull
                keyAlias = DEV_KEY_ALIAS
                keyPassword = providers.environmentVariable(ENV_DEV_PASSWORD).orNull
            }
        }
    }
    // AGP reports a missing password as "Keystore file not set": name the real cause first.
    if (keystore != null && providers.environmentVariable(ENV_DEV_PASSWORD).orNull.isNullOrEmpty()) {
        tasks.configureEach {
            if (name == "validateSigningDebug") {
                doFirst { throw GradleException("$ENV_DEV_KEYSTORE is set but $ENV_DEV_PASSWORD is not.") }
            }
        }
    }
    // Dev builds only: the full SDK may not ship to Play.
    dependencies {
        add("debugImplementation", libs.library("firebase-appdistribution"))
    }
}
