// AGP 9 compiles Kotlin itself; the classpath entry pins which Kotlin version it uses.
buildscript {
    dependencies {
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
}
