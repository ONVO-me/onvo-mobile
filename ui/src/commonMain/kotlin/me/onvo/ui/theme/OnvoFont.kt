package me.onvo.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import me.onvo.ui.common.AppLocale
import me.onvo.ui.common.LocalAppLocale

/**
 * SF-like iOS Dynamic Type scale (Apple HIG default / Large size category) plus
 * ONVO's rounded headline variants (`onvoTitle`, `onvoHeadline`).
 *
 * Uses the native system font (SF Pro on iOS, Roboto on Android) in English, and
 * pairs cleanly with [LocalArabicFontFamily] when the active locale is Arabic.
 */
object OnvoFont {
    private val activeFamily: FontFamily
        @Composable
        @ReadOnlyComposable
        get() =
            if (LocalAppLocale.current == AppLocale.Ar) {
                LocalArabicFontFamily.current ?: FontFamily.SansSerif
            } else {
                FontFamily.SansSerif
            }

    val largeTitle: TextStyle
        @Composable
        @ReadOnlyComposable
        get() =
            TextStyle(
                fontFamily = activeFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 34.sp,
                lineHeight = 41.sp,
                letterSpacing = 0.37.sp,
            )

    val title1: TextStyle
        @Composable
        @ReadOnlyComposable
        get() =
            TextStyle(
                fontFamily = activeFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 28.sp,
                lineHeight = 34.sp,
                letterSpacing = 0.36.sp,
            )

    val title2: TextStyle
        @Composable
        @ReadOnlyComposable
        get() =
            TextStyle(
                fontFamily = activeFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 22.sp,
                lineHeight = 28.sp,
                letterSpacing = 0.35.sp,
            )

    val title3: TextStyle
        @Composable
        @ReadOnlyComposable
        get() =
            TextStyle(
                fontFamily = activeFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 20.sp,
                lineHeight = 25.sp,
                letterSpacing = 0.38.sp,
            )

    val headline: TextStyle
        @Composable
        @ReadOnlyComposable
        get() =
            TextStyle(
                fontFamily = activeFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp,
                lineHeight = 22.sp,
                letterSpacing = (-0.41).sp,
            )

    val body: TextStyle
        @Composable
        @ReadOnlyComposable
        get() =
            TextStyle(
                fontFamily = activeFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 17.sp,
                lineHeight = 22.sp,
                letterSpacing = (-0.41).sp,
            )

    val callout: TextStyle
        @Composable
        @ReadOnlyComposable
        get() =
            TextStyle(
                fontFamily = activeFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
                lineHeight = 21.sp,
                letterSpacing = (-0.32).sp,
            )

    val subheadline: TextStyle
        @Composable
        @ReadOnlyComposable
        get() =
            TextStyle(
                fontFamily = activeFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                letterSpacing = (-0.24).sp,
            )

    val footnote: TextStyle
        @Composable
        @ReadOnlyComposable
        get() =
            TextStyle(
                fontFamily = activeFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                letterSpacing = (-0.08).sp,
            )

    val caption1: TextStyle
        @Composable
        @ReadOnlyComposable
        get() =
            TextStyle(
                fontFamily = activeFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.sp,
            )

    val caption2: TextStyle
        @Composable
        @ReadOnlyComposable
        get() =
            TextStyle(
                fontFamily = activeFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 11.sp,
                lineHeight = 13.sp,
                letterSpacing = 0.07.sp,
            )

    /** Screen header title (`Font.system(.title2, design: .rounded).weight(.bold)`). */
    val onvoTitle: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = title2.copy(fontWeight = FontWeight.Bold)

    /** Rounded section headline (`Font.system(.headline, design: .rounded)`). */
    val onvoHeadline: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = headline
}
