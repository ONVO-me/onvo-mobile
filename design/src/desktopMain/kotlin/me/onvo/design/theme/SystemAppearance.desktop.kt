package me.onvo.design.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable

@Composable
actual fun rememberSystemAppearance(): SystemAppearance = SystemAppearance(isDark = isSystemInDarkTheme())

@Composable
actual fun SystemBars(isDark: Boolean) = Unit

@Composable
internal actual fun ShareThemeChoice(choice: ThemeChoice) = Unit
