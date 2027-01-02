plugins {
    alias(libs.plugins.onvo.kmp.android.library)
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
        }
        androidMain.dependencies {
            implementation(libs.kotlinx.coroutines.android)
            implementation(libs.ktor.client.okhttp)
            api(libs.okhttp)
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
            // Media3 ExoPlayer & Transformer for audio/video playback, trim & compress
            implementation(libs.media3.exoplayer)
            implementation(libs.media3.common)
            implementation(libs.media3.transformer)
            implementation(libs.media3.effect)
            // Music that goes on in the background, with the controls of the system
            implementation(libs.media3.session)
            // Activity Result APIs (PickVisualMedia photo picker) for AndroidImagePicker.
            // activity-ktx (not activity-compose) — :platform must not depend on Compose.
            implementation(libs.androidx.activity.ktx)
            implementation(libs.androidx.exifinterface)
            // Google Play Billing for Android ONVO Plus subscriptions.
            implementation(libs.play.billing.ktx)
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
