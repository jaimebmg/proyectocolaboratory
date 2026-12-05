// Root build script. Plugins are put on the buildscript classpath here (instead of
// a plugins {} block) so that the Android plugins are only resolved when the :app
// module is part of the build (see settings.gradle.kts).
val withApp: Boolean =
    providers.gradleProperty("withApp").orNull == "true" || System.getenv("CI") != null

buildscript {
    val kotlinVersion = "2.0.21"
    val agpVersion = "8.7.3"
    val includeApp = providers.gradleProperty("withApp").orNull == "true" || System.getenv("CI") != null
    repositories {
        mavenCentral()
        gradlePluginPortal()
        if (includeApp) {
            google()
        }
    }
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:$kotlinVersion")
        if (includeApp) {
            classpath("com.android.tools.build:gradle:$agpVersion")
            classpath("org.jetbrains.kotlin:compose-compiler-gradle-plugin:$kotlinVersion")
        }
    }
}
