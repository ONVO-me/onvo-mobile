package me.onvo.feature.settings.help

import androidx.compose.runtime.Composable
import me.onvo.design.components.ActionRow
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.RowAccessory
import me.onvo.design.text.tr
import me.onvo.feature.settings.common.SettingsPage
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Sheet

@Composable
fun LicensesRoot() {
    val navigator = LocalNavigator.current
    LicensesScreen({ navigator.present(Sheet.Page(it)) }, navigator::back)
}

/** The open source work inside the app. Compare it with `gradle/libs.versions.toml` when a library changes. */
@Composable
fun LicensesScreen(
    onOpen: (page: String) -> Unit,
    onBack: () -> Unit,
) {
    SettingsPage(tr("settings.about.licenses"), onBack) {
        GroupedSection(footer = tr("settings.about.licensesText")) {
            for (project in projects) {
                ActionRow(project.name, { onOpen(project.page) }, detail = project.license, accessory = RowAccessory.Chevron)
            }
        }
    }
}

internal data class Project(
    val name: String,
    val license: String,
    val page: String,
)

private const val APACHE = "Apache 2.0"

internal val projects =
    listOf(
        Project("AndroidX and Jetpack Compose", APACHE, "https://github.com/androidx/androidx/blob/androidx-main/LICENSE.txt"),
        Project("AndroidX Media3", APACHE, "https://github.com/androidx/media/blob/release/LICENSE"),
        Project("Coil", APACHE, "https://github.com/coil-kt/coil/blob/main/LICENSE.txt"),
        Project("Compose Multiplatform", APACHE, "https://github.com/JetBrains/compose-multiplatform/blob/master/LICENSE.txt"),
        Project("Firebase Android SDK", APACHE, "https://github.com/firebase/firebase-android-sdk/blob/main/LICENSE"),
        Project("Koin", APACHE, "https://github.com/InsertKoinIO/koin/blob/main/LICENSE"),
        Project("Kotlin", APACHE, "https://github.com/JetBrains/kotlin/blob/master/license/LICENSE.txt"),
        Project("Ktor", APACHE, "https://github.com/ktorio/ktor/blob/main/LICENSE"),
        Project("LiveKit Android SDK", APACHE, "https://github.com/livekit/client-sdk-android/blob/main/LICENSE"),
        Project("Lobe Icons", "MIT", "https://github.com/lobehub/lobe-icons/blob/master/LICENSE"),
        Project("OkHttp and Okio", APACHE, "https://github.com/square/okhttp/blob/master/LICENSE.txt"),
        Project("SQLite", "Public domain", "https://www.sqlite.org/copyright.html"),
        Project("WebRTC", "BSD 3-Clause", "https://webrtc.googlesource.com/src/+/refs/heads/main/LICENSE"),
    )
