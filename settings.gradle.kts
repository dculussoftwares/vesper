pluginManagement {
    includeBuild("build-logic")
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    // Downloads the JDK 17 toolchain when it is not installed locally.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
    }
}

rootProject.name = "Vesper"

include(":app")
include(":kids")
include(":kidsmode")
include(":core:model")
include(":core:analytics")
include(":core:ui")
include(":core:update")
include(":core:navigation")
include(":core:data")
include(":core:usage")
include(":core:blocking")
include(":core:sync")
include(":core:testing")
include(":feature:onboarding")
include(":feature:home")
include(":feature:block")
include(":feature:devices")
include(":feature:insights")
include(":feature:account")
