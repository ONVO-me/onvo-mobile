package me.onvo.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import platform.UIKit.UIApplication
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene

/**
 * Mirrors the chosen ONVO theme onto iOS windows so UIKit chrome (Nativra bars,
 * sheets, alerts, status bar) matches even when the user overrides the system theme.
 */
@Composable
internal actual fun PlatformThemeAppearance(dark: Boolean) {
    SideEffect {
        val style =
            if (dark) {
                UIUserInterfaceStyle.UIUserInterfaceStyleDark
            } else {
                UIUserInterfaceStyle.UIUserInterfaceStyleLight
            }
        UIApplication.sharedApplication.connectedScenes.forEach { scene ->
            val windowScene = scene as? UIWindowScene ?: return@forEach
            windowScene.windows.forEach { win ->
                (win as? UIWindow)?.overrideUserInterfaceStyle = style
            }
        }
    }
}
