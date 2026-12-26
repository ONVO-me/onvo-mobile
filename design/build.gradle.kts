plugins {
    alias(libs.plugins.onvo.kmp.compose.android.library)
    alias(libs.plugins.kotlinSerialization)
}

// The design system: tokens, fonts, icons, glass, components. It knows nothing about accounts,
// posts or games. It passes Compose on, so that screens need this module only.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(compose.runtime)
            api(compose.foundation)
            api(compose.animation)
            api(compose.material3)
            api(compose.ui)
            api(compose.components.resources)
            api(compose.components.uiToolingPreview)
            api(libs.nativra.ui)
            api(libs.nativra.cupertino.icons)
            api(libs.kotlinx.collections.immutable)
            implementation(projects.core)
            implementation(projects.platform)
            implementation(libs.coil.compose)
            implementation(libs.coil.svg)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.datetime)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.lifecycle.runtime.compose)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.coil.gif)
            implementation(libs.coil.network.okhttp)
            implementation(libs.media3.exoplayer)
            implementation(libs.media3.common)
        }
        val desktopMain by getting {
            dependencies {
                implementation(libs.coil.network.okhttp)
            }
        }
        val iosMain by getting {
            dependencies {
                implementation(libs.coil.network.ktor)
            }
        }
        val desktopTest by getting {
            dependencies {
                implementation(projects.testkit)
                implementation(compose.desktop.currentOs)
                implementation(compose.desktop.uiTestJUnit4)
            }
        }
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "me.onvo.design.resources"
    generateResClass = always
}
