// Root build script. Module-specific config lives in each module's build.gradle.kts
// via convention plugins from :build-logic.

plugins {
    // Apply with `apply false` so plugins are resolved but not applied to root.
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.kotlinJvm) apply false
    alias(libs.plugins.kotlinSerialization) apply false
    alias(libs.plugins.kotlinComposeCompiler) apply false
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidLibrary) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.googleServices) apply false
    alias(libs.plugins.firebaseCrashlytics) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.ktlint) apply false
}

// Apply detekt + ktlint to all subprojects via convention. Individual modules opt in via
// the `onvo.detekt` convention plugin which configures the source sets correctly.

tasks.register("clean", Delete::class) {
    delete(layout.buildDirectory)
}
