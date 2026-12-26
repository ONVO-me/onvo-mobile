import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    id("org.jetbrains.kotlin.android")
    alias(libs.plugins.kotlinComposeCompiler)
}

// A small app that shows the design system on a device, without accounts and without a server.
// It is the place to look at glass, movement and frame times. It never ships.
android {
    namespace = "me.onvo.gallery"
    compileSdk =
        libs.versions.android.compileSdk
            .get()
            .toInt()

    defaultConfig {
        applicationId = "me.onvo.gallery"
        minSdk =
            libs.versions.android.minSdk
                .get()
                .toInt()
        targetSdk =
            libs.versions.android.targetSdk
                .get()
                .toInt()
        versionCode = 1
        versionName = "1"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
            // Frame times only mean something without the debug runtime.
            isDebuggable = false
        }
    }
    sourceSets["main"].assets.srcDir("../design/src/desktopTest/resources")
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation(projects.design)
    implementation(projects.core)
    implementation(libs.androidx.activity.compose)
}
