import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/*
 * Files on the phone: one atomic write shared by the app and the core modules.
 * Plain Kotlin, no android.*, the tests run on the plain JVM.
 */
plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    testImplementation(libs.junit)
}
