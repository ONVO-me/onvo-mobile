package me.onvo.design.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

/** True when surfaces sit over blurred cover/look colors (e.g. Link tab, ChatThemeView). */
val LocalIsOnGlow = compositionLocalOf { false }

/** Parses `#rrggbb` or `#rrggbbaa` hex colors (invalid strings return [Color.Transparent]). */
fun parseHexColor(text: String?): Color {
    val clean = text?.trim()?.removePrefix("#").orEmpty()
    if (clean.length != 6 && clean.length != 8) return Color.Transparent
    val value = clean.toLongOrNull(16) ?: return Color.Transparent
    return if (clean.length == 6) {
        Color(
            red = ((value shr 16) and 0xFF).toInt(),
            green = ((value shr 8) and 0xFF).toInt(),
            blue = (value and 0xFF).toInt(),
        )
    } else {
        Color(
            red = ((value shr 24) and 0xFF).toInt(),
            green = ((value shr 16) and 0xFF).toInt(),
            blue = ((value shr 8) and 0xFF).toInt(),
            alpha = (value and 0xFF).toInt(),
        )
    }
}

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
    /** The same on glass with a game behind it. A little of the blur comes through. */
    val cardOnBlur: Color,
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
    /** Buttons and rows on the blurred colors of a picture. */
    val glowFill: Color,
    /** Gray text on blurred colors. */
    val glowText: Color,
    /** The same buttons and rows on a plain card. */
    val plainFill: Color,
    val danger: Color,
    val dangerSoft: Color,
    /** Behind white icons, such as in a swipe. */
    val dangerFill: Color,
    val warning: Color,
    val star: Color,
    val heart: Color,
    val repost: Color,
    val save: Color,
    val saveOnArt: Color,
    val success: Color,
    val verified: Color,
    /** The faint inner edge that separates art from a background of the same tone. */
    val artEdge: Color,
) {
    companion object {
        val Lemon = Color(0xFFC1FB55)
        val Ink = Color(0xFF060705)
        val DangerFill = Color(0xFFD92B2F)
        val SaveOnArt = Color(0xFF5CB4FF)

        /** Light behind the pictures of Build. */
        val BrandGlow = Lemon.copy(alpha = 0.22f)

        val Light =
            OnvoColors(
                isDark = false,
                canvas = Color(0xFFFFFFFF),
                card = Color(0xFFF7F8F5),
                cardRaised = Color(0xFFF5F6F2),
                cardOnBlur = Color(0xFFF5F6F2).copy(alpha = 0.66f),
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
                onActionSecondary = Color(0xFF111609).copy(alpha = 0.68f),
                accent = Color(0xFF1B1E17),
                onAccent = Color(0xFFFFFFFF),
                ring = Color(0xFF75A000),
                accentSoft = Color(0xFFEDF7DA),
                glowFill = Color.White.copy(alpha = 0.55f),
                glowText = Color(0xFF1A1C16).copy(alpha = 0.74f),
                plainFill = Color(0xFF2A3415).copy(alpha = 0.08f),
                danger = Color(0xFFD32529),
                dangerSoft = Color(0xFFD32529).copy(alpha = 0.08f),
                dangerFill = DangerFill,
                warning = Color(0xFF8A5200),
                star = Color(0xFFC75B04),
                heart = Color(0xFFD81B56),
                repost = Color(0xFF0B7A43),
                save = Color(0xFF076ECA),
                saveOnArt = SaveOnArt,
                success = Color(0xFF3E7A00),
                verified = Color(0xFF076ECA),
                artEdge = Color.Black.copy(alpha = 0.06f),
            )

        val Dark =
            OnvoColors(
                isDark = true,
                canvas = Color(0xFF000000),
                card = Color(0xFF0F0F0F),
                cardRaised = Color(0xFF1C1C1C),
                cardOnBlur = Color(0xFF1C1C1C).copy(alpha = 0.66f),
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
                onActionSecondary = Color(0xFF111609).copy(alpha = 0.68f),
                accent = Lemon,
                onAccent = Color(0xFF111609),
                ring = Lemon,
                accentSoft = Lemon.copy(alpha = 0.12f),
                glowFill = Color.White.copy(alpha = 0.15f),
                glowText = Color.White.copy(alpha = 0.76f),
                plainFill = Color.White.copy(alpha = 0.13f),
                danger = Color(0xFFFF4E4D),
                dangerSoft = Color(0xFFFF4E4D).copy(alpha = 0.15f),
                dangerFill = DangerFill,
                warning = Color(0xFFFFC25C),
                star = Color(0xFFFFAE42),
                heart = Color(0xFFFF5C7A),
                repost = Color(0xFF3DDC84),
                save = Color(0xFF5CB4FF),
                saveOnArt = SaveOnArt,
                success = Lemon,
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
