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
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.zxing.core)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.timber)

    testImplementation(project(":core:testing"))
    testImplementation(kotlin("test"))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
