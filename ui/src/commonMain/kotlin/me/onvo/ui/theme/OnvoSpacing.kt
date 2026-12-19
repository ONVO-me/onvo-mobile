package me.onvo.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Spacing tokens.
 *
 * New iOS-aligned code should use the companion constants directly:
 * `OnvoSpacing.xs` (4), `sm` (8), `md` (12), `lg` (16), `xl` (24), `xxl` (32).
 *
 * The data-class instance (`OnvoTheme.spacing`) is preserved for legacy RN-era callers
 * until every feature migrates to the iOS scale.
 */
@Immutable
data class OnvoSpacing(
    val xxs: Dp = 2.dp,
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 16.dp,
    val xl: Dp = 20.dp,
    val xxl: Dp = 24.dp,
    val xxxl: Dp = 32.dp,
    val huge: Dp = 40.dp,
    val giant: Dp = 64.dp,
    val xxsHalf: Dp = 10.dp,
    val rowH: Dp = 15.dp,
    val pillH: Dp = 50.dp,
    val pageHeader: Dp = 110.dp,
    val pageHeaderShort: Dp = 55.dp,
) {
    /** Canonical iOS spacing scale (`DesignSystem/Theme/OnvoLayout.swift`: 4/8/12/16/24/32). */
    companion object {
        val xs: Dp = 4.dp
        val sm: Dp = 8.dp
        val md: Dp = 12.dp
        val lg: Dp = 16.dp
        val xl: Dp = 24.dp
        val xxl: Dp = 32.dp
    }
}

@Immutable
data class OnvoIconSizes(
    val xxs: Dp = 12.dp,
    val xs: Dp = 16.dp,
    val sm: Dp = 20.dp,
    val md: Dp = 24.dp,
    val lg: Dp = 32.dp,
    val xl: Dp = 40.dp,
    val xxl: Dp = 56.dp,
    val avatarSm: Dp = 32.dp,
    val avatarMd: Dp = 40.dp,
    val avatarLg: Dp = 56.dp,
    val avatarXl: Dp = 100.dp,
    val chevron: Dp = 18.dp,
    val social: Dp = 22.dp,
    val verifiedLg: Dp = 28.dp,
    val actionCircle: Dp = 45.dp,
    val avatarHuge: Dp = 100.dp,
    val avatarMega: Dp = 120.dp,
)

@Immutable
data class OnvoElevations(
    val none: Dp = 0.dp,
    val low: Dp = 2.dp,
    val medium: Dp = 4.dp,
    val high: Dp = 8.dp,
    val modal: Dp = 16.dp,
)

val LocalOnvoSpacing = staticCompositionLocalOf { OnvoSpacing() }
val LocalOnvoIconSizes = staticCompositionLocalOf { OnvoIconSizes() }
val LocalOnvoElevations = staticCompositionLocalOf { OnvoElevations() }
