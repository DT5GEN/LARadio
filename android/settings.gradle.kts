import java.net.URI
import java.security.MessageDigest

pluginManagement {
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
/*
 * Embedded Xray core (AndroidLibXrayLite, docs/PROGRESS.md D-045, D-069). The 60 MB AAR is not kept in git: it is
 * downloaded once, checked against its SHA-256 and placed into a local Maven repository, so every module resolves it
 * like an ordinary dependency (libs.libv2ray). A plain local .aar file in a library module breaks the IDE model.
 * Keep the version in sync with gradle/libs.versions.toml.
 */
val xrayVersion = "26.11.9"
val xraySha256 = "cdfef146218233a31a8b52c8b1016557730d3b63fc121d4c84cacea50e669155"
val xrayRepo = file("xray/libs/maven")
run {
    fun sha(f: File) = MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) }
    val dir = File(xrayRepo, "com/github/2dust/libv2ray/$xrayVersion")
    val aar = File(dir, "libv2ray-$xrayVersion.aar")
    if (!aar.exists() || sha(aar) != xraySha256) {
        dir.mkdirs()
        val earlier = file("xray/libs/libv2ray.aar") // downloaded by the previous build setup
        val part = File(dir, "libv2ray.part")
        if (earlier.exists() && sha(earlier) == xraySha256) {
            earlier.copyTo(part, overwrite = true)
        } else {
            URI("https://github.com/2dust/AndroidLibXrayLite/releases/download/v$xrayVersion/libv2ray.aar").toURL().openStream().use { i ->
                part.outputStream().use { o -> i.copyTo(o) }
            }
        }
        check(sha(part) == xraySha256) { "libv2ray.aar: checksum mismatch" }
        part.copyTo(aar, overwrite = true)
        part.delete()
    }
    val pom = File(dir, "libv2ray-$xrayVersion.pom")
    if (!pom.exists()) {
        pom.writeText(
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<project xmlns=\"http://maven.apache.org/POM/4.0.0\"><modelVersion>4.0.0</modelVersion>" +
                "<groupId>com.github.2dust</groupId><artifactId>libv2ray</artifactId><version>$xrayVersion</version><packaging>aar</packaging></project>\n"
        )
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven {
            url = uri(xrayRepo)
            content { includeGroup("com.github.2dust") }
        }
    }
}
rootProject.name = "SantaMonicaRadio"
include(":app")
include(":xray")
include(":core:weather")
include(":core:lyrics")
include(":core:ai")
include(":core:playback")
include(":core:io")
include(":core:skins")
include(":core:update")
