package me.onvo.design.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import me.onvo.design.motion.PressIndication

internal val LocalOnvoColors = staticCompositionLocalOf { OnvoColors.Dark }
internal val LocalOnvoType = staticCompositionLocalOf<OnvoType> { error("OnvoTheme is missing") }

/** "en" or "ar". `tr()` reads it, so a change of the language redraws every text. */
val LocalLanguage = staticCompositionLocalOf { "en" }

object OnvoTheme {
    val colors: OnvoColors
        @Composable @ReadOnlyComposable
        get() = LocalOnvoColors.current
    val type: OnvoType
        @Composable @ReadOnlyComposable
        get() = LocalOnvoType.current

    /** Springs and transitions that follow the system's wish for less movement. */
    val motion: OnvoMotionScheme
        @Composable @ReadOnlyComposable
        get() = if (LocalReduceMotion.current) reducedMotion else fullMotion
}

private val pressIndication = PressIndication()
private val fullMotion = OnvoMotionScheme(isReduced = false)
private val reducedMotion = OnvoMotionScheme(isReduced = true)

/** The theme of the running app: the person's choices on top of what the system asks for. */
@Composable
fun OnvoAppTheme(
    choice: ThemeChoice,
    language: String,
    content: @Composable () -> Unit,
) {
    val system = rememberSystemAppearance()
    val isDark =
        when (choice) {
            ThemeChoice.System -> system.isDark
            ThemeChoice.Light -> false
            ThemeChoice.Dark -> true
        }
    SystemBars(isDark)
    ShareThemeChoice(choice)
    OnvoTheme(isDark, language, system.highContrast, system.reduceMotion, content)
}

/**
 * Colors, fonts, direction and language for everything below it. Pictures, previews and parts
 * with a fixed look use it directly; the app starts with [OnvoAppTheme].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnvoTheme(
    isDark: Boolean = isSystemInDarkTheme(),
    language: String = "en",
    highContrast: Boolean = false,
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors =
        remember(isDark, highContrast) {
            (if (isDark) OnvoColors.Dark else OnvoColors.Light).let { if (highContrast) it.strong() else it }
        }
    val isArabic = language == "ar"
    val family = rememberOnvoFamily(language)
    val type = remember(family, isArabic) { OnvoType.of(family, isArabic) }
    val scheme =
        remember(colors) {
            val base = if (colors.isDark) darkColorScheme() else lightColorScheme()
            base.copy(
                primary = colors.action,
                onPrimary = colors.onAction,
                secondary = colors.accent,
                onSecondary = colors.onAccent,
                background = colors.canvas,
                onBackground = colors.text,
                surface = colors.canvas,
                onSurface = colors.text,
                onSurfaceVariant = colors.textSecondary,
                surfaceContainer = colors.cardRaised,
                surfaceContainerHigh = colors.cardRaised,
                surfaceContainerLow = colors.sheet,
                error = colors.danger,
                outline = colors.hairline,
                outlineVariant = colors.hairline,
            )
        }
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalOnvoColors provides colors,
            LocalOnvoType provides type,
            LocalLanguage provides language,
            LocalReduceMotion provides reduceMotion,
            LocalLayoutDirection provides if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr,
            LocalContentColor provides colors.text,
            LocalTextStyle provides type.body,
            LocalTextSelectionColors provides remember(colors) { TextSelectionColors(colors.ring, colors.ring.copy(alpha = 0.32f)) },
            // Nothing in the app ripples, not even what comes from Material.
            LocalIndication provides pressIndication,
            LocalRippleConfiguration provides null,
            content = content,
        )
    }
}
