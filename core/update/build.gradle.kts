plugins {
    id("vesper.android.library.compose")
}

android {
    namespace = "com.dculus.vesper.core.update"
}

dependencies {
    implementation(project(":core:ui"))
    implementation(libs.play.app.update)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.timber)

    testImplementation(kotlin("test"))
    testImplementation(libs.junit4)
}
