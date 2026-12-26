plugins {
    `kotlin-dsl`
}

group = "me.onvo.buildlogic"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    compileOnly(libs.kotlin.gradlePlugin)
    compileOnly(libs.kotlin.serialization.gradlePlugin)
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.compose.gradlePlugin)
    compileOnly(libs.compose.compiler.gradlePlugin)
    compileOnly(libs.detekt.gradlePlugin)
    compileOnly(libs.ktlint.gradlePlugin)
}

gradlePlugin {
    plugins {
        register("onvoKmp") {
            id = "onvo.kmp"
            implementationClass = "OnvoKotlinMultiplatformConventionPlugin"
        }
        register("onvoKmpAndroidLibrary") {
            id = "onvo.kmp.android.library"
            implementationClass = "OnvoKmpAndroidLibraryConventionPlugin"
        }
        register("onvoKmpComposeAndroidLibrary") {
            id = "onvo.kmp.compose.android.library"
            implementationClass = "OnvoKmpComposeAndroidLibraryConventionPlugin"
        }
        register("onvoAndroidApplication") {
            id = "onvo.android.application"
            implementationClass = "OnvoAndroidApplicationConventionPlugin"
        }
        register("onvoFeature") {
            id = "onvo.feature"
            implementationClass = "OnvoFeatureConventionPlugin"
        }
        register("onvoDetekt") {
            id = "onvo.detekt"
            implementationClass = "OnvoDetektConventionPlugin"
        }
    }
}
