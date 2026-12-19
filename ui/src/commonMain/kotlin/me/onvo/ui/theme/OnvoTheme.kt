package me.onvo.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import me.onvo.domain.settings.ThemePreference

@Composable
fun OnvoTheme(
    themePreference: ThemePreference = ThemePreference.System,
    content: @Composable () -> Unit,
) {
    val useDark = resolveDarkTheme(themePreference, isSystemInDarkTheme())
    val colors = if (useDark) DarkPalette else LightPalette
    val materialScheme = if (useDark) materialDarkScheme() else materialLightScheme()
    PlatformThemeAppearance(useDark)
    val arabicFamily = LocalArabicFontFamily.current
    val typography =
        OnvoTypography().let { base ->
            if (arabicFamily != null) base.applyFontFamily(arabicFamily) else base
        }

    CompositionLocalProvider(
        LocalOnvoIsDark provides useDark,
        LocalOnvoColors provides colors,
        LocalOnvoSpacing provides OnvoSpacing(),
        LocalOnvoIconSizes provides OnvoIconSizes(),
        LocalOnvoElevations provides OnvoElevations(),
        LocalOnvoShapes provides OnvoShapes(),
        LocalOnvoTypography provides typography,
    ) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = materialTypography(typography),
            content = content,
        )
    }
}

internal fun resolveDarkTheme(
    preference: ThemePreference,
    systemDark: Boolean,
): Boolean =
    when (preference) {
        ThemePreference.System -> systemDark
        ThemePreference.Light -> false
        ThemePreference.Dark -> true
    }

/**
 * Legacy theme accessor preserved for RN-era screens during migration.
 * New iOS-aligned features should read [OnvoColor], [OnvoRadius], [OnvoSpacing] companion
 * constants, and [OnvoFont] directly.
 */
object OnvoTheme {
    @Deprecated(
        message = "Use OnvoColor semantic tokens instead of the legacy RN palette.",
        replaceWith = ReplaceWith("OnvoColor"),
    )
    val colors: OnvoColors
        @Composable get() =
            androidx.compose.runtime
                .remember(LocalOnvoColors) { LocalOnvoColors }
                .let { it.current }

    @Deprecated(
        message = "Use OnvoSpacing companion tokens (xs/sm/md/lg/xl/xxl).",
        replaceWith = ReplaceWith("OnvoSpacing"),
    )
    val spacing: OnvoSpacing @Composable get() = LocalOnvoSpacing.current

    val iconSizes: OnvoIconSizes @Composable get() = LocalOnvoIconSizes.current
    val elevations: OnvoElevations @Composable get() = LocalOnvoElevations.current
    val shapes: OnvoShapes @Composable get() = LocalOnvoShapes.current

    @Deprecated(
        message = "Use OnvoFont semantic text styles instead of legacy RN typography.",
        replaceWith = ReplaceWith("OnvoFont"),
    )
    val typography: OnvoTypography @Composable get() = LocalOnvoTypography.current
}
