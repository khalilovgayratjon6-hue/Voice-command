// AGP 9 compiles Kotlin itself, so org.jetbrains.kotlin.android is intentionally absent.
// This classpath entry pins the Kotlin version used by that built-in support.
buildscript {
    dependencies {
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
}
