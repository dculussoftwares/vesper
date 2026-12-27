plugins {
    id("vesper.android.application.compose")
    id("vesper.android.hilt")
    id("vesper.android.instrumented-test")
}

android {
    namespace = "com.dculus.vesper"

    defaultConfig {
        applicationId = "com.dculus.vesper"
        // Anonymous analytics upload (only after the person opts in). Debug builds log events instead of sending
        // them, unless built with -Pvesper.analytics.debugUpload=true.
        buildConfigField("boolean", "ANALYTICS_UPLOAD", "true")
    }

    buildTypes {
        getByName("debug") {
            val debugUpload = providers.gradleProperty("vesper.analytics.debugUpload").orNull == "true"
            buildConfigField("boolean", "ANALYTICS_UPLOAD", debugUpload.toString())
        }
    }

    buildFeatures {
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:analytics"))
    implementation(project(":core:ui"))
    implementation(project(":core:update"))
    implementation(project(":core:data"))
    implementation(project(":core:usage"))
    implementation(project(":core:blocking"))
    implementation(project(":core:sync"))
    implementation(project(":feature:onboarding"))
    implementation(project(":feature:home"))
    implementation(project(":feature:block"))
    implementation(project(":feature:devices"))
    implementation(project(":feature:insights"))
    implementation(project(":feature:account"))

    implementation(project(":core:navigation"))

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.analytics)
    implementation(libs.firebase.messaging)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.work.runtime)
    // Play In-App Review (the rating card). Only Vesper asks for one: keep it out of core modules, :kids uses those.
    // Not review-ktx: it refers to a Play services annotation that is not published, which fails R8.
    implementation(libs.play.review)
    implementation(libs.kotlinx.coroutines.play.services)
    // Home screen widget; only Vesper has one.
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.preview)
    debugImplementation(libs.androidx.glance.appwidget.preview)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler) // without it WorkManager cannot create this module's @HiltWorker classes
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.timber)

    testImplementation(project(":core:testing"))
    testImplementation(kotlin("test"))
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.glance.appwidget.testing)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.work.testing)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
