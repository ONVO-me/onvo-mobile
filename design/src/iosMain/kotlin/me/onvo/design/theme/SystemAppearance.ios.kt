package me.onvo.design.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import platform.UIKit.UIAccessibilityDarkerSystemColorsEnabled
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled
import platform.UIKit.UIApplication
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene

@Composable
actual fun rememberSystemAppearance(): SystemAppearance = SystemAppearance(
    isDark = isSystemInDarkTheme(),
    highContrast = UIAccessibilityDarkerSystemColorsEnabled(),
    reduceMotion = UIAccessibilityIsReduceMotionEnabled(),
)

/**
 * Intentionally does NOT mutate `UIWindow.overrideUserInterfaceStyle` so transient dark overlays
 * (Story viewer, full-screen player, avatar viewer) never permanently hijack the app into Dark
 * Mode (D-007). App-level theme overrides flow solely through [ShareThemeChoice].
 */
@Composable
actual fun SystemBars(isDark: Boolean) = Unit

/**
 * Mirrors the user's explicit ONVO theme choice onto iOS windows.
 * `ThemeChoice.System` sets `UIUserInterfaceStyleUnspecified` so `isSystemInDarkTheme()` always
 * tracks the genuine OS trait.
 */
@Composable
internal actual fun ShareThemeChoice(choice: ThemeChoice) {
    SideEffect {
        val style =
            when (choice) {
                ThemeChoice.Dark -> UIUserInterfaceStyle.UIUserInterfaceStyleDark
                ThemeChoice.Light -> UIUserInterfaceStyle.UIUserInterfaceStyleLight
                ThemeChoice.System -> UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
            }
        UIApplication.sharedApplication.connectedScenes.forEach { scene ->
            val windowScene = scene as? UIWindowScene ?: return@forEach
            windowScene.windows.forEach { win ->
                (win as? UIWindow)?.overrideUserInterfaceStyle = style
            }
        }
    }
}
