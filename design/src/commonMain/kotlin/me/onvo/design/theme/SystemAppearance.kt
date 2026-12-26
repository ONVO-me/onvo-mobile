package me.onvo.design.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable

/** What the person chose in the settings of the app. */
enum class ThemeChoice { System, Light, Dark }

/** What the system asks of every app. */
@Immutable
data class SystemAppearance(
    val isDark: Boolean = false,
    val highContrast: Boolean = false,
    val reduceMotion: Boolean = false,
)

/** The current wishes of the system. A change in the system settings recomposes the caller. */
@Composable
expect fun rememberSystemAppearance(): SystemAppearance

/**
 * Colors the icons of the status and navigation bar for what lies behind them.
 *
 * The theme does this for the whole app. A screen over dark art calls it again with
 * `isDark = true`; the last caller wins, and the theme's choice returns when the screen leaves.
 */
@Composable
expect fun SystemBars(isDark: Boolean)

/**
 * Tells the system which theme the person chose, so that the splash screen of the next start and
 * system dialogs match. Android 12 and newer keep it for the app.
 */
@Composable
internal expect fun ShareThemeChoice(choice: ThemeChoice)
