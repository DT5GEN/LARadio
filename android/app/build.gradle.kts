import java.net.URI
import java.security.MessageDigest

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.smradio"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.smradio"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        // the Xray core is ~33 MB per processor: only phones (no x86 emulators)
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
    }
    lint {
        // existing findings are reported (see the CI artifact "reports") but do not fail the build yet
        abortOnError = false
        htmlReport = true
        xmlReport = true
    }
    testOptions {
        // android.util.Log and friends return defaults instead of throwing in plain JVM tests
        unitTests.isReturnDefaultValues = true
    }
}

// Embedded Xray core (AndroidLibXrayLite). The 60 MB AAR is not kept in git: it is downloaded once into libs/ and checked.
val xrayVersion = "v26.11.9"
val xraySha256 = "cdfef146218233a31a8b52c8b1016557730d3b63fc121d4c84cacea50e669155"
val xrayAar = layout.projectDirectory.file("libs/libv2ray.aar").asFile
val fetchXray by tasks.registering {
    outputs.file(xrayAar)
    doLast {
        fun sha(f: File) = MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) }
        if (xrayAar.exists() && sha(xrayAar) == xraySha256) return@doLast
        xrayAar.parentFile.mkdirs()
        val part = File(xrayAar.parentFile, "libv2ray.aar.part")
        URI("https://github.com/2dust/AndroidLibXrayLite/releases/download/$xrayVersion/libv2ray.aar").toURL().openStream().use { i ->
            part.outputStream().use { o -> i.copyTo(o) }
        }
        check(sha(part) == xraySha256) { "libv2ray.aar: контрольная сумма не совпала" }
        part.copyTo(xrayAar, overwrite = true)
        part.delete()
    }
}

dependencies {
    implementation(files(xrayAar).builtBy(fetchXray))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore.preferences)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.session)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.okhttp)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}
