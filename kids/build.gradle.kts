plugins {
    id("vesper.android.application.compose")
    id("vesper.android.hilt")
    id("vesper.android.instrumented-test")
}

android {
    namespace = "com.dculus.vesper.kids"

    defaultConfig {
        applicationId = "com.dculus.vesper.kids"
    }
}

dependencies {
    // The child-phone code lives in :kidsmode; this module is the standalone app around it.
    implementation(project(":kidsmode"))
    implementation(project(":core:model"))
    // The analytics interface only, bound to NoAnalytics (NoAnalyticsModule). Never depend on :app's client.
    implementation(project(":core:analytics"))
    implementation(project(":core:navigation"))
    implementation(project(":core:ui"))
    implementation(project(":core:update"))
    implementation(project(":feature:onboarding"))
    implementation(project(":core:data"))
    implementation(project(":core:usage"))
    implementation(project(":core:blocking"))
    implementation(project(":core:sync"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.hilt.work)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.timber)

    testImplementation(project(":core:testing"))
    testImplementation(kotlin("test"))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
