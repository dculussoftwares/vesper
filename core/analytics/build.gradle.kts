// The analytics contract only: an interface, the consent states and the event names. No network code lives here,
// so Vesper Kids (which uses :feature:onboarding) gets nothing that can send data. The OpenPanel client is in :app.
plugins {
    id("vesper.jvm.library")
}

dependencies {
    api(libs.kotlinx.coroutines.core)
    testImplementation(kotlin("test"))
}
