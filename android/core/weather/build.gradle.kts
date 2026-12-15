import kotlinx.kover.gradle.plugin.dsl.CoverageUnit
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/*
 * The weather and the weather glass as plain Kotlin (docs/PROGRESS.md D-114): the data (Open-Meteo), the strength of
 * frost and fog, the frost crystals, the fog drops, wiping and breathing on the glass. No Android here — the build
 * itself refuses android.*, and the tests run on the plain JVM (./gradlew :core:weather:test). Drawing, preferences
 * and the microphone stay in the app.
 */
plugins {
    alias(libs.plugins.kotlin.jvm)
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
                    minBound(92)
                    minBound(70, CoverageUnit.BRANCH)
                }
            }
        }
    }
}
