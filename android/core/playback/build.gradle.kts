import kotlinx.kover.gradle.plugin.dsl.CoverageUnit
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/*
 * Playback and recording logic as plain Kotlin (docs/PROGRESS.md D-114, D-119): the catalog model, choosing a stream,
 * recovery after drops, the delay behind the live broadcast, restoring the last station, ICY metadata, the REC
 * button, frame sync of recordings, scheduled plans, MP4 tags, the equalizer filter. The build refuses android.*,
 * the tests run on the plain JVM. ExoPlayer, the service, files and notifications stay in the app.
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
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)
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
                    minBound(96)
                    minBound(72, CoverageUnit.BRANCH)
                }
            }
        }
    }
}
