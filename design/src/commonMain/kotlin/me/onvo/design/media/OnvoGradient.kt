package me.onvo.design.media

import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** Shading that keeps text readable over game art and photos, in any theme. */
object OnvoGradient {
    /** Under a title at the bottom edge of a cover. */
    val ArtBottom: Brush =
        Brush.verticalGradient(
            0f to Color.Transparent,
            0.35f to Color.Black.copy(alpha = 0.18f),
            1f to Color.Black.copy(alpha = 0.78f),
        )

    /** Under the status bar and glass buttons at the top edge of a cover. */
    val ArtTop: Brush = Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.46f), 1f to Color.Transparent)

    /**
     * Under the bar of a page whose art runs up to the top edge. In the color of the page, because
     * the clock is dark in light, and only as strong as the clock needs.
     */
    fun artUnderBar(isDark: Boolean): Brush = if (isDark) underBarDark else underBarLight

    private val underBarDark = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.44f), Color.Black.copy(alpha = 0f)))
    private val underBarLight = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.6f), Color.White.copy(alpha = 0f)))

    /** Fades art into the page below it. */
    fun artTo(canvas: Color): Brush = Brush.verticalGradient(
        0f to canvas.copy(alpha = 0f),
        0.72f to canvas.copy(alpha = 0.72f),
        1f to canvas,
    )
}

/** Shade for text at the bottom of a picture. */
fun Modifier.artScrim(): Modifier = background(OnvoGradient.ArtBottom)
