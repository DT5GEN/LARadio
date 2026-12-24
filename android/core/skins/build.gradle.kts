import kotlinx.kover.gradle.plugin.dsl.CoverageUnit
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/*
 * Header looks: free photos of Los Angeles from Wikimedia Commons (authors, licenses), which photos are shown now,
 * where the polaroids and collage slices lie. The HTTP client and the drawing are in the app.
 * Plain Kotlin (docs/PROGRESS.md D-114): the build refuses android.*, the tests run on the plain JVM.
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
                    minBound(98)
                    minBound(81, CoverageUnit.BRANCH)
                }
            }
        }
    }
}
