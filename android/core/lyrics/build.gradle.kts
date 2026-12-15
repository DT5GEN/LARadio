import kotlinx.kover.gradle.plugin.dsl.CoverageUnit
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/*
 * Song lyrics: LRCLIB (search, cache), LRC parsing, the line under the playing position, paragraphs, saved lyrics.
 * Plain Kotlin (docs/PROGRESS.md D-114): the build refuses android.*, the tests run on the plain JVM.
 */
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kover)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":core:io"))
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.okhttp)
    testImplementation(libs.junit)
}

kover {
    currentProject {
        createVariant("coverage") { add("jvm") }
    }
    reports {
        variant("coverage") {
            // coverage floor (D-159), percent of lines and of branches: raised as tests are added, never lowered
            verify {
                rule {
                    minBound(97)
                    minBound(85, CoverageUnit.BRANCH)
                }
            }
        }
    }
}
