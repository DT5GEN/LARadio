import java.net.URI
import java.security.MessageDigest

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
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

// AndroidLibXrayLite: the 60 MB AAR is not kept in git, it is downloaded once into libs/ and checked.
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
    // compiled against here, packaged by the app module
    compileOnly(files(xrayAar).builtBy(fetchXray))
    api(libs.kotlinx.serialization.json)
}
