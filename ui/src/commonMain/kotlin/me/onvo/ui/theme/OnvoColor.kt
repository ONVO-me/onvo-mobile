package me.onvo.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** Whether the active [OnvoTheme] is rendering in dark appearance. */
val LocalOnvoIsDark = staticCompositionLocalOf { false }

/**
 * Pixel-faithful iOS brand & UIKit semantic color tokens.
 * Mirrors `apps/ios/Sources/DesignSystem/Theme/OnvoColor.swift` plus Apple HIG
 * system semantic colors for light and dark appearances.
 */
object OnvoColor {
    // --- Brand & product accents ---

    val brandLight = Color(0xFF6D3DF5)
    val brandDark = Color(0xFF8B6CFF)

    val brand: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = brandLight, dark = brandDark)

    val brandGradientStart = Color(0xFF6D3DF5)
    val brandGradientEnd = Color(0xFF4D2AA8)

    val brandGradient: Brush
        get() = Brush.linearGradient(colors = listOf(brandGradientStart, brandGradientEnd))

    val brandGlow = Color(0xFF8B6CFF).copy(alpha = 0.35f)

    val likeActive = Color(0xFFF43F5E)
    val repostActive = Color(0xFFFB923C)

    val destructive: Color
        @Composable
        @ReadOnlyComposable
        get() = red

    val verified: Color
        @Composable
        @ReadOnlyComposable
        get() = brand

    /**
     * Shared card surface for posts, inbox rows, and notification rows.
     * Light: solid `secondarySystemGroupedBackground`; Dark: `0.55` alpha over `systemGroupedBackground`.
     */
    val cardFill: Color
        @Composable
        @ReadOnlyComposable
        get() {
            val base = secondarySystemGroupedBackground
            return if (LocalOnvoIsDark.current) base.copy(alpha = 0.55f) else base
        }

    // --- UIKit Label / Foreground colors ---

    val label: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFF000000), dark = Color(0xFFFFFFFF))

    /** SwiftUI `Color.primary` equivalent. */
    val primary: Color
        @Composable
        @ReadOnlyComposable
        get() = label

    val secondaryLabel: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0x993C3C43), dark = Color(0x99EBEBF5))

    val tertiaryLabel: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0x4D3C3C43), dark = Color(0x4DEBEBF5))

    val quaternaryLabel: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0x2E3C3C43), dark = Color(0x2EEBEBF5))

    val placeholderText: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0x4D3C3C43), dark = Color(0x4DEBEBF5))

    val separator: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0x4A3C3C43), dark = Color(0x99545458))

    val opaqueSeparator: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFFC6C6C8), dark = Color(0xFF38383A))

    val link: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFF007AFF), dark = Color(0xFF0A84FF))

    // --- UIKit System Backgrounds ---

    val systemBackground: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFFFFFFFF), dark = Color(0xFF000000))

    val secondarySystemBackground: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFFF2F2F7), dark = Color(0xFF1C1C1E))

    val tertiarySystemBackground: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFFFFFFFF), dark = Color(0xFF2C2C2E))

    val systemGroupedBackground: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFFF2F2F7), dark = Color(0xFF000000))

    val secondarySystemGroupedBackground: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFFFFFFFF), dark = Color(0xFF1C1C1E))

    val tertiarySystemGroupedBackground: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFFF2F2F7), dark = Color(0xFF2C2C2E))

    // --- UIKit System Fills ---

    val systemFill: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0x33787880), dark = Color(0x5C787880))

    val secondarySystemFill: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0x29787880), dark = Color(0x52787880))

    val tertiarySystemFill: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0x1F767680), dark = Color(0x3D767680))

    val quaternarySystemFill: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0x14747480), dark = Color(0x2E767680))

    // --- UIKit System Grays ---

    val systemGray: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFF8E8E93), dark = Color(0xFF8E8E93))

    val systemGray2: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFFAEAEB2), dark = Color(0xFF636366))

    val systemGray3: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFFC7C7CC), dark = Color(0xFF48484A))

    val systemGray4: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFFD1D1D6), dark = Color(0xFF3A3A3C))

    val systemGray5: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFFE5E5EA), dark = Color(0xFF2C2C2E))

    val systemGray6: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFFF2F2F7), dark = Color(0xFF1C1C1E))

    // --- UIKit System Accents ---

    val red: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFFFF3B30), dark = Color(0xFFFF453A))

    val orange: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFFFF9500), dark = Color(0xFFFF9F0A))

    val yellow: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFFFFCC00), dark = Color(0xFFFFD60A))

    val green: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFF34C759), dark = Color(0xFF30D158))

    val mint: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFF00C7BE), dark = Color(0xFF63E6E2))

    val teal: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFF30B0C7), dark = Color(0xFF40C8E0))

    val cyan: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFF32ADE6), dark = Color(0xFF64D2FF))

    val blue: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFF007AFF), dark = Color(0xFF0A84FF))

    val indigo: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFF5856D6), dark = Color(0xFF5E5CE6))

    val purple: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFFAF52DE), dark = Color(0xFFBF5AF2))

    val pink: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFFFF2D55), dark = Color(0xFFFF375F))

    val brown: Color
        @Composable
        @ReadOnlyComposable
        get() = dynamic(light = Color(0xFFA2845E), dark = Color(0xFFAC8E68))

    @Composable
    @ReadOnlyComposable
    fun dynamic(
        light: Color,
        dark: Color,
    ): Color = if (LocalOnvoIsDark.current) dark else light
}
