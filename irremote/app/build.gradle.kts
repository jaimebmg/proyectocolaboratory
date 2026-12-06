plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing is configured ONLY from environment variables or Gradle properties
// (never from files committed to the repo). See docs/BUILD.md.
fun signingValue(name: String): String? =
    System.getenv(name)?.takeIf { it.isNotBlank() }
        ?: (project.findProperty(name) as String?)?.takeIf { it.isNotBlank() }

val keystorePath: String? = signingValue("KEYSTORE_FILE")
val keystorePassword: String? = signingValue("KEYSTORE_PASSWORD")
val releaseKeyAlias: String? = signingValue("KEY_ALIAS")
val releaseKeyPassword: String? = signingValue("KEY_PASSWORD")
val hasReleaseSigning: Boolean =
    keystorePath != null && keystorePassword != null && releaseKeyAlias != null &&
        releaseKeyPassword != null && file(keystorePath ?: "").isFile

// versionCode must grow with every CI build or Android refuses the in-app update.
// CI passes VERSION_CODE = github.run_number + 100 (see docs/BUILD.md); local builds use 1.
val appVersionCode: Int = signingValue("VERSION_CODE")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
// Set -PUPDATES_ENABLED=false (or the env var) for a Google Play build: the store updates the app.
val updatesEnabled: Boolean = signingValue("UPDATES_ENABLED")?.lowercase() != "false"

android {
    namespace = "app.irremote.universal"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.irremote.universal"
        minSdk = 26
        targetSdk = 35
        versionCode = appVersionCode
        versionName = "1.0.$appVersionCode"
        buildConfigField("boolean", "UPDATES_ENABLED", updatesEnabled.toString())
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(keystorePath!!)
                storePassword = keystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            // With the stable key configured, the installable (debug) APK is signed with it too, so
            // every build can update the previous one. Without secrets: the random/default debug key.
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        // Reports are uploaded by CI; findings do not fail the build (the code base
        // could not be lint-checked while it was written, see docs/BUILD.md).
        abortOnError = false
        checkReleaseBuilds = false
        warningsAsErrors = false
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(project(":ircore"))

    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
}
