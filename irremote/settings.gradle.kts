pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        if (providers.gradleProperty("withApp").orNull == "true" || System.getenv("CI") != null) {
            google()
        }
    }
}

// IR Remote Universal - multi-module build.
//
// ":app" (Android) is included only when -PwithApp=true is passed or when the
// CI environment variable is defined (GitHub Actions defines CI=true). This
// lets ":ircore:test" run on machines without the Android SDK / Google Maven.
val withApp: Boolean =
    providers.gradleProperty("withApp").orNull == "true" || System.getenv("CI") != null

rootProject.name = "irremote"

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
    repositories {
        mavenCentral()
        if (withApp) {
            google()
        }
    }
}

include(":ircore")
if (withApp) {
    include(":app")
}
