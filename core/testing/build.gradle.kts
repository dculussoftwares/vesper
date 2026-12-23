plugins {
    id("vesper.android.library")
}

android {
    namespace = "com.dculus.vesper.core.testing"
}

dependencies {
    api(project(":core:data"))
    api(project(":core:model"))
    api(project(":core:blocking"))
    api(project(":core:analytics"))
    api(libs.kotlinx.coroutines.test)
    api(libs.junit4)
    // Instrumented-test harness (HiltTestRunner); Hilt's test artifact is only used by androidTest source sets.
    api(libs.androidx.test.runner)
    api(libs.androidx.test.ext.junit)
    api(libs.hilt.android.testing)
}
