plugins {
    alias(libs.plugins.onvo.kmp.compose.android.library)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            // Compose Multiplatform
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(compose.components.uiToolingPreview)
            implementation(compose.materialIconsExtended)

            implementation(projects.core)
            implementation(projects.domain)
            implementation(projects.presentation)
            // :ui needs :platform interfaces (ImagePicker, ShareSheet, Haptics, BiometricAuth, Clipboard)
            // for direct UI-triggered platform calls. :ui still must NOT depend on :data.
            implementation(projects.platform)

            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.collections.immutable)
            implementation(libs.kotlinx.datetime)
            implementation(libs.kotlinx.serialization.json)

            // Lifecycle + ViewModel KMP + Compose integration
            implementation(libs.lifecycle.viewmodel)
            implementation(libs.lifecycle.viewmodel.compose)
            implementation(libs.lifecycle.viewmodel.savedstate)
            implementation(libs.lifecycle.runtime.compose)

            // Navigation 3 (Compose Multiplatform). The per-tab back stacks stay plain
            // SnapshotStateList<OnvoRoute>; NavDisplay renders them (backStack: List<T>, T : Any —
            // NavKey not required). navigation3-ui is the JetBrains CMP fork (iOS variants present);
            // it pulls Google's KMP navigation3-runtime (NavKey/NavEntry/entryProvider) transitively,
            // declared here explicitly for the direct entryProvider/decorator imports.
            implementation(libs.navigation3.ui)
            implementation(libs.navigation3.runtime)
            // Entry-scoped ViewModel decorator (rememberViewModelStoreNavEntryDecorator): per-screen
            // ViewModelStore cleared on pop. Version-aligned with lifecycle 2.10.0 (no pre-release bump).
            implementation(libs.lifecycle.viewmodel.navigation3)

            // Koin Compose
            implementation(project.dependencies.platform(libs.koin.bom))
            implementation(libs.koin.compose)
            implementation(libs.koin.compose.viewmodel)
            implementation(libs.koin.compose.viewmodel.navigation)

            // Coil
            implementation(libs.coil.compose)
            implementation(libs.coil.network.ktor)

            // Nativra 1.0.0 — native controls (iOS Liquid Glass / UIKit bars, sheets, dialogs, icons)
            implementation(libs.nativra.ui)
            implementation(libs.nativra.navigation)
            implementation(libs.nativra.cupertino.icons)
            implementation(libs.nativra.file.picker.coil)

            // QR code encoder (Compose Multiplatform — rememberQrCodePainter)
            implementation(libs.qrose)

            // Legacy WebView (to be removed once legacy drawing/browser migrate to nativra-webview)
            implementation(libs.compose.webview)

            // Media player abstraction lives in :platform; concrete UI integration
            // (MediaMP / direct ExoPlayer / AVPlayer / VLCJ) wired per-platform in Phase 10+.

            implementation(libs.kermit)
        }
        androidMain.dependencies {
            implementation(libs.media3.exoplayer)
            implementation(libs.media3.ui)
            // androidx.activity.compose.BackHandler — system back-button handling for the
            // Android target's PlatformBackHandler actual (CMP's common backhandler package
            // is not on this module's classpath).
            implementation(libs.androidx.activity.compose)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.core)
        }
    }
}

compose.resources {
    publicResClass = false
    packageOfResClass = "me.onvo.ui.resources"
    generateResClass = auto
}
