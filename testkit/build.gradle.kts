plugins {
    alias(libs.plugins.onvo.kmp.compose.android.library)
}

// Pictures of screens and sample data for tests. Nothing here ships in the app.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core)
            api(projects.domain)
            api(projects.navigation)
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.ui)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.collections.immutable)
            implementation(libs.kotlinx.datetime)
        }
        val desktopMain by getting {
            dependencies {
                api(compose.desktop.uiTestJUnit4)
                implementation(compose.desktop.currentOs)
                implementation(libs.coil.compose)
                implementation(libs.lifecycle.viewmodel)
                implementation(libs.lifecycle.viewmodel.compose)
                implementation(libs.lifecycle.runtime.compose)
                implementation(libs.kotlinx.coroutines.swing)
                api(libs.kotlinx.coroutines.test)
            }
        }
    }
}
