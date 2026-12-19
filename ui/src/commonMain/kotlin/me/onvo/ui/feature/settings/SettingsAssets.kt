package me.onvo.ui.feature.settings

import androidx.compose.runtime.staticCompositionLocalOf
import org.jetbrains.compose.resources.DrawableResource

/**
 * Per the `:ui` -> `:composeApp` module-graph rule, drawables generated in
 * `composeApp/composeResources/` cannot be referenced from `:ui` directly.
 * Settings rows use these via [LocalSettingsIcons]; the values are provided in
 * `composeApp/App.kt` alongside [me.onvo.ui.feature.auth.LocalLoginIcons].
 *
 * RN reference: `screens/Settings/Main.jsx:20-67` ships seven rows, each with a
 * 24dp leading PNG (one per row, under `assets/icons/settings/`) and a shared
 * 24dp trailing chevron PNG (`chevron right-18-1696832403.png`).
 *
 * Any `null` field signals the underlying drawable is missing from the
 * `composeApp/composeResources/drawable/` directory; rows render without a
 * leading icon in that case rather than failing to compile.
 */
@Deprecated("Superseded by CupertinoIcons in iOS-parity SettingsRoot; kept until App.kt removes LocalSettingsIcons.")
data class SettingsIcons(
    val profile: DrawableResource,
    val account: DrawableResource,
    val safety: DrawableResource,
    val inbox: DrawableResource,
    val notifications: DrawableResource,
    val timeline: DrawableResource,
    val language: DrawableResource,
    val chevronRight: DrawableResource,
)

@Deprecated("Superseded by CupertinoIcons in iOS-parity SettingsRoot; kept until App.kt removes LocalSettingsIcons.")
val LocalSettingsIcons = staticCompositionLocalOf<SettingsIcons?> { null }
