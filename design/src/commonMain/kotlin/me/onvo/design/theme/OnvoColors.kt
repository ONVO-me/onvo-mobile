package me.onvo.design.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * The ONVO palette. Ink on lemon is the brand pair and is the same in both themes.
 * Everything else has a light and a dark value that match the web client's `palette.css`.
 *
 * Lemon is for doing: solid actions, own chat bubbles, badges. On white, lemon text or thin
 * lemon icons have no contrast, so marks and links use [accent] instead.
 *
 * Colors of text are opaque, because joined Arabic letters overlap and would show it. What is faded
 * as a whole, such as a disabled button, uses `Modifier.alpha`.
 */
@Immutable
data class OnvoColors(
    val isDark: Boolean,
    /** Page background. */
    val canvas: Color,
    /** Cards and grouped rows on the canvas. */
    val card: Color,
    /** Menus, popovers and cards that sit on a sheet. */
    val cardRaised: Color,
    /** Sheets that are not glass. */
    val sheet: Color,
    /** Fields, chips and secondary buttons. See-through, so that they stand out on a card as much as on the page. */
    val fill: Color,
    /** A pressed or hovered neutral surface. */
    val fillPressed: Color,
    /** A received chat bubble. */
    val bubble: Color,
    /** One-pixel separators and card outlines. */
    val hairline: Color,
    val text: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    /** Fill of the primary action. */
    val action: Color,
    val actionPressed: Color,
    /** Text and icons on [action]. */
    val onAction: Color,
    /** Quiet text on [action], such as the time in an own chat bubble. */
    val onActionSecondary: Color,
    /** Selected icons, links and the app tint. */
    val accent: Color,
    /** Text on a solid [accent] or [text] surface. */
    val onAccent: Color,
    /** Story rings, live marks and focus. */
    val ring: Color,
    /** A very soft lemon wash behind notices and selected rows. */
    val accentSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val warning: Color,
    val star: Color,
    val heart: Color,
    val repost: Color,
    val verified: Color,
    /** The faint inner edge that separates art from a background of the same tone. */
    val artEdge: Color,
) {
    companion object {
        val Lemon = Color(0xFFC1FB55)
        val Ink = Color(0xFF060705)

        /** Light behind the pictures of Build. */
        val BrandGlow = Lemon.copy(alpha = 0.22f)

        val Light =
            OnvoColors(
                isDark = false,
                canvas = Color(0xFFFFFFFF),
                card = Color(0xFFF7F8F5),
                cardRaised = Color(0xFFFFFFFF),
                sheet = Color(0xFFFFFFFF),
                fill = Color(0xFF2A3415).copy(alpha = 0.06f),
                fillPressed = Color(0xFF2A3415).copy(alpha = 0.12f),
                bubble = Color(0xFFF0F2EC),
                hairline = Color(0xFFE6E9E1),
                text = Color(0xFF1B1E17),
                textSecondary = Color(0xFF5C6356),
                textTertiary = Color(0xFF656C5D),
                action = Lemon,
                actionPressed = Color(0xFFAFE941),
                onAction = Color(0xFF111609),
                onActionSecondary = Color(0xFF495F21),
                accent = Color(0xFF1B1E17),
                onAccent = Color(0xFFFFFFFF),
                ring = Color(0xFF75A000),
                accentSoft = Color(0xFFEDF7DA),
                danger = Color(0xFFB61A32),
                dangerSoft = Color(0xFFB61A32).copy(alpha = 0.08f),
                warning = Color(0xFF8A5200),
                star = Color(0xFFC75B04),
                heart = Color(0xFFD81B56),
                repost = Color(0xFF3E7A00),
                verified = Color(0xFF076ECA),
                artEdge = Color.Black.copy(alpha = 0.06f),
            )

        val Dark =
            OnvoColors(
                isDark = true,
                canvas = Color(0xFF000000),
                card = Color(0xFF0F0F0F),
                cardRaised = Color(0xFF1A1A1A),
                sheet = Color(0xFF131313),
                fill = Color.White.copy(alpha = 0.08f),
                fillPressed = Color.White.copy(alpha = 0.14f),
                bubble = Color(0xFF1C1C1C),
                hairline = Color.White.copy(alpha = 0.10f),
                text = Color(0xFFFFFFFF),
                textSecondary = Color(0xFFA8A8A8),
                textTertiary = Color(0xFF858585),
                action = Lemon,
                actionPressed = Color(0xFFCDFC77),
                onAction = Color(0xFF111609),
                onActionSecondary = Color(0xFF495F21),
                accent = Lemon,
                onAccent = Color(0xFF111609),
                ring = Lemon,
                accentSoft = Lemon.copy(alpha = 0.12f),
                danger = Color(0xFFFC756B),
                dangerSoft = Color(0xFFFC756B).copy(alpha = 0.14f),
                warning = Color(0xFFFFC25C),
                star = Color(0xFFFFAE42),
                heart = Color(0xFFFF5C7A),
                repost = Lemon,
                verified = Color(0xFF79BEFF),
                artEdge = Color.White.copy(alpha = 0.09f),
            )
    }

    /** For the system's high contrast setting. */
    fun strong(): OnvoColors = if (isDark) {
        copy(
            hairline = Color.White.copy(alpha = 0.32f),
            textSecondary = Color(0xFFD6D6D6),
            textTertiary = Color(0xFFBDBDBD),
        )
    } else {
        copy(hairline = Color(0xFFB9BFB0), textSecondary = Color(0xFF40463B), textTertiary = Color(0xFF4A5145))
    }
}
