package me.onvo.feature.share.card

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import me.onvo.design.theme.OnvoColors

/**
 * The colors of one template. They are fixed: a card looks the same whatever theme the phone of
 * its author uses.
 */
@Immutable
internal data class CardPalette(
    val text: Color,
    val secondary: Color,
    /** Fills the button and the seal, with [onAccent] on top. */
    val accent: Color,
    val onAccent: Color,
    val ring: Color,
    val connector: Color,
) {
    companion object {
        val InkText = OnvoColors.Light.onAction
        val Quiet = OnvoColors.Light.textSecondary

        val Light = CardPalette(InkText, Quiet, InkText, OnvoColors.Lemon, OnvoColors.Light.hairline, Color(0xFFC9CFC2))
        val Mono = CardPalette(Color.Black, Color(0xFF6E6E6E), Color.Black, Color.White, Color.Black, Color(0xFFC8C8C8))

        /** White text straight on a dark scene. The accent is what tells the scenes apart. */
        fun scene(
            accent: Color = OnvoColors.Lemon,
            onAccent: Color = InkText,
        ) = CardPalette(
            text = Color.White,
            secondary = Color.White.copy(alpha = 0.74f),
            accent = accent,
            onAccent = onAccent,
            ring = Color.White.copy(alpha = 0.6f),
            connector = Color.White.copy(alpha = 0.4f),
        )
    }
}
