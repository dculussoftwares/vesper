import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies

/**
 * The languages both apps are translated into, as resource folder names. Text that libraries bring along in any other
 * language is left out. A new language needs a folder in every module that has strings, and a line here.
 */
private val APP_LOCALES = listOf("en", "hi", "b+es+419", "pt-rBR", "in")
private val PSEUDO_LOCALES = listOf("en-rXA", "ar-rXB")

class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) =
        with(target) {
            pluginManager.apply(libs.plugin("android-application"))
            configureAndroid()
            applyGoogleServicesIfConfigured()
            configureRelease()
            configureDevBuild()
            extensions.configure<ApplicationExtension> {
                defaultConfig.targetSdk = TARGET_SDK
                // Lists the languages below in Android's per-app language setting (Android 13+).
                androidResources.generateLocaleConfig = true
                androidResources.localeFilters += APP_LOCALES
            }
            extensions.configure<ApplicationAndroidComponentsExtension> {
                onVariants(selector().withBuildType("debug")) {
                    it.androidResources.localeFilters.addAll(PSEUDO_LOCALES)
                }
            }
            dependencies {
                add("testImplementation", libs.library("junit4"))
            }
        }
}

class AndroidApplicationComposeConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) =
        with(target) {
            pluginManager.apply("vesper.android.application")
            configureCompose()
        }
}

class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) =
        with(target) {
            pluginManager.apply(libs.plugin("android-library"))
            configureAndroid()
            dependencies {
                add("testImplementation", libs.library("junit4"))
            }
        }
}

class AndroidLibraryComposeConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) =
        with(target) {
            pluginManager.apply("vesper.android.library")
            configureCompose()
        }
}

/**
 * Feature modules: Compose + Hilt + `:core:ui`, `:core:model`, `:core:data`, `:core:navigation`, `:core:analytics`.
 * Never another feature.
 */
class AndroidFeatureConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) =
        with(target) {
            pluginManager.apply("vesper.android.library.compose")
            pluginManager.apply("vesper.android.hilt")
            dependencies {
                add("implementation", project(":core:ui"))
                add("implementation", project(":core:model"))
                add("implementation", project(":core:data"))
                add("implementation", project(":core:navigation"))
                add("implementation", project(":core:analytics"))
                add("implementation", libs.library("androidx-navigation-compose"))
                add("implementation", libs.library("androidx-hilt-navigation-compose"))
            }
        }
}

class AndroidHiltConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) =
        with(target) {
            pluginManager.apply(libs.plugin("ksp"))
            pluginManager.apply(libs.plugin("hilt"))
            dependencies {
                add("implementation", libs.library("hilt-android"))
                add("ksp", libs.library("hilt-compiler"))
            }
        }
}

class AndroidRoomConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) =
        with(target) {
            pluginManager.apply(libs.plugin("ksp"))
            extensions.configure<com.google.devtools.ksp.gradle.KspExtension> {
                // Schemas are exported to <module>/schemas and committed; CI fails on drift without a version bump.
                arg("room.schemaLocation", "${project.projectDir}/schemas")
            }
            dependencies {
                add("implementation", libs.library("androidx-room-runtime"))
                add("implementation", libs.library("androidx-room-ktx"))
                add("ksp", libs.library("androidx-room-compiler"))
            }
        }
}
