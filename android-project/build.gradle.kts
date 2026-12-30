// Top-level Gradle Kotlin DSL build file for NEXORA Launcher (com.nexora.launcher)
// Kept alongside build.gradle until Android CI / device verification completes cutover.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
}

tasks.register<Delete>("clean") {
    delete(rootProject.layout.buildDirectory)
}
