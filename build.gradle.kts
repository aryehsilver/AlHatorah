// AGP 9 compiles Kotlin itself ("built-in Kotlin") and bundles an older Kotlin
// Gradle plugin; putting KGP on the classpath here upgrades it to our version.
buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
