plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kover)
}

/**
 * Embedded Xray core (hidden routing feature, docs/PROGRESS.md D-045): link parsing and the in-process core.
 * Kept apart from the app so the radio code does not depend on the 60 MB native library.
 */
android {
    namespace = "app.smradio.xray"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    lint {
        abortOnError = false
    }
}

dependencies {
    // downloaded into a local Maven repository by settings.gradle.kts
    implementation(libs.libv2ray)
    api(libs.kotlinx.serialization.json)

    // the link parsing is plain Kotlin: its tests run on the JVM (./gradlew :xray:testDebugUnitTest)
    testImplementation(libs.junit)
}

kover {
    currentProject {
        createVariant("coverage") { add("debug") }
    }
}
