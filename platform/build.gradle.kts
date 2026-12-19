plugins {
    alias(libs.plugins.onvo.kmp.compose.android.library)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.collections.immutable)
            implementation(libs.kotlinx.datetime)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.multiplatform.settings)
            implementation(libs.multiplatform.settings.coroutines)
            implementation(libs.ktor.client.core)
            implementation(libs.kermit)

            // Nativra 1.0.0 platform bridges (share, pickers, webview, permissions)
            api(libs.nativra.share)
            api(libs.nativra.file.picker)
            api(libs.nativra.camera.picker)
            api(libs.nativra.webview)
            api(libs.nativra.permissions)
        }
        androidMain.dependencies {
            implementation(libs.kotlinx.coroutines.android)
            implementation(libs.ktor.client.okhttp)
            implementation(project.dependencies.platform(libs.firebase.bom))
            implementation(libs.firebase.messaging)
            implementation(libs.firebase.crashlytics)
            implementation(libs.play.services.ads)
            // Custom Tabs for the OAuth bridge (used in AndroidWebOAuth.kt)
            implementation(libs.androidx.browser)
            // Encrypted SharedPreferences for AndroidSecureStorage (MasterKey.Builder +
            // EncryptedSharedPreferences.create). The 1.1.0-alpha line provides the
            // MasterKey builder API the code uses (1.0.0 only has the deprecated MasterKeys).
            implementation(libs.androidx.security.crypto)
            // Media3 ExoPlayer for the AudioPlayer actual
            implementation(libs.media3.exoplayer)
            implementation(libs.media3.common)
            // Activity Result APIs (PickVisualMedia photo picker) for AndroidImagePicker.
            implementation(libs.androidx.activity.ktx)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        val desktopMain by getting {
            dependencies {
                implementation(libs.ktor.client.cio)
                implementation(libs.kotlinx.coroutines.swing)
            }
        }
    }
}
