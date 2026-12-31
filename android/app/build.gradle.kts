import java.util.Properties
import kotlinx.kover.gradle.plugin.dsl.CoverageUnit

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kover)
}

/** What git says about this copy of the sources; empty where there is no git. */
fun git(vararg args: String): String = runCatching {
    providers.exec {
        commandLine("git", *args)
        workingDir = rootDir
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim()
}.getOrDefault("")

/*
 * Which edition is installed (D-174): the build number is the number of commits, so it grows with every merge and an
 * update always installs over the older one; the commit itself is in the log and in the crash reports.
 */
val buildNumber = git("rev-list", "--count", "HEAD").toIntOrNull() ?: 1
/*
 * A release is two files (D-201): `-PtwoFiles` builds the usual one for 64-bit processors only, some 45 MB smaller to
 * download, and "universal" with both, for old phones. Without it (Run, installDebug) there is one file with both.
 */
val twoFiles = project.hasProperty("twoFiles")

val commit = git("rev-parse", "--short=7", "HEAD").ifEmpty { "?" } +
    if (git("status", "--porcelain", "--untracked-files=no").isEmpty()) "" else "-dirty"

android {
    namespace = "app.smradio"
    // Compose 1.13 and core 1.19 are built against Android 17.1 (API 37.1); the app still targets 35 (D-161)
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "app.smradio"
        minSdk = 26
        targetSdk = 35
        // CI passes the version from the release tag (v0.3.0 → 0.3.0)
        versionCode = buildNumber
        versionName = "${(project.findProperty("versionName") as String?) ?: "0.11.0"}-$buildNumber"
        buildConfigField("String", "COMMIT", "\"$commit\"")
        // the Xray core is ~33 MB per processor: only phones (no x86 emulators)
        if (!twoFiles) ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }
    splits {
        abi {
            isEnable = twoFiles
            reset()
            include("arm64-v8a")
            isUniversalApk = true
        }
    }
    // the filter above does not go together with splits: the universal file would take the emulators' processors too
    if (twoFiles) packaging { jniLibs { excludes += listOf("lib/x86/**", "lib/x86_64/**") } }

    /*
     * Release signing (docs/RELEASE.md). The key never goes into git: locally from keystore.properties (git-ignored),
     * in CI from secrets written into the same file by .github/workflows/release.yml. Without it the release APK is
     * built unsigned.
     */
    val keystore = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { f ->
        Properties().apply { f.inputStream().use { load(it) } }
    }
    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = rootProject.file(keystore.getProperty("storeFile"))
            storePassword = keystore.getProperty("storePassword")
            keyAlias = keystore.getProperty("keyAlias")
            keyPassword = keystore.getProperty("keyPassword")
            // v3 beside v2, the same key: Android 9 and newer read v3, Android 8 reads v2
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    buildTypes {
        debug {
            // with the release key "Run" installs over the app on the owner's phone and keeps its data (D-174);
            // without keystore.properties (CI, another computer) the usual debug key
            if (keystore != null) signingConfig = signingConfigs.getByName("release")
            versionNameSuffix = "-dev"
        }
        release {
            // R8: shrink and obfuscate; keep rules for the Xray core (JNI) in proguard-rules.pro
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (keystore != null) signingConfig = signingConfigs.getByName("release")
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
        // strict once the baseline exists: a new finding fails the build. The findings that were there before (D-120)
        // are listed in lint-baseline.xml (made by ./gradlew :app:updateLintBaseline) and fixed one by one.
        val lintBaseline = file("lint-baseline.xml")
        // every text is in every language, and no language has a text of its own
        error += setOf("MissingTranslation", "ExtraTranslation")
        abortOnError = lintBaseline.exists()
        baseline = lintBaseline
        htmlReport = true
        xmlReport = true
    }
    testOptions {
        // android.util.Log and friends return defaults instead of throwing in plain JVM tests
        unitTests.isReturnDefaultValues = true
        // Compose screen tests on Robolectric read the app's strings and fonts (D-146)
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(project(":xray"))
    implementation(project(":core:weather"))
    implementation(project(":core:lyrics"))
    implementation(project(":core:ai"))
    implementation(project(":core:playback"))
    implementation(project(":core:io"))
    implementation(project(":core:skins"))
    implementation(project(":core:update"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.savedstate)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.datastore.preferences)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.session)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.camera.core)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.okhttp)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.mlkit.translate)
    implementation(libs.mlkit.language.id)
    implementation(libs.mlkit.subject)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // Compose screens tested on the JVM (D-146)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.robolectric)
    debugImplementation(libs.compose.ui.test.manifest)
}

// Robolectric loads a whole Android into the test JVM: the default 512 MB runs out on the Compose screen tests (D-146)
tasks.withType<Test>().configureEach {
    maxHeapSize = "2g"
}

kover {
    currentProject {
        createVariant("coverage") { add("debug") }
    }
    reports {
        filters {
            excludes {
                // generated by the build, not written by us (the same filter as in the merged report of the root)
                classes("*.BuildConfig", "*.R", "*.R\$*", "*ComposableSingletons*")
            }
        }
        variant("coverage") {
            // coverage floor (D-159), percent of lines and of branches: raised as tests are added, never lowered
            verify {
                rule {
                    minBound(68)
                    minBound(45, CoverageUnit.BRANCH)
                }
            }
        }
    }
}
