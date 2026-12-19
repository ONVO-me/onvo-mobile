package me.onvo.ui.feature.share.cards

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import me.onvo.ui.feature.share.CardEditorial
import me.onvo.ui.feature.share.CardPalette
import me.onvo.ui.feature.share.SeededRng
import me.onvo.ui.feature.share.ShareCardData
import me.onvo.ui.feature.share.SoftGlow

private const val MIDNIGHT_STAR_SEED: ULong = 42UL
private const val MIDNIGHT_STAR_COUNT: Int = 58

/**
 * Midnight (free) — deep indigo night sky with a deterministic 58-star scatter
 * (`SeededRng(42UL)`) and cool periwinkle/violet glows. Mirrors iOS `MidnightCard.swift`.
 */
@Composable
fun MidnightCard(data: ShareCardData) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0.05f, 0.05f, 0.16f),
                        Color(0.11f, 0.08f, 0.25f),
                    ),
                    start = Offset.Zero,
                    end = Offset.Infinite,
                ),
            ),
    ) {
        Starfield()

        SoftGlow(
            color = Color(0.42f, 0.44f, 0.98f).copy(alpha = 0.32f),
            centerX = 0.82f,
            centerY = 0.12f,
            radius = 300.dp,
        )
        SoftGlow(
            color = Color(0.55f, 0.35f, 0.85f).copy(alpha = 0.22f),
            centerX = 0.18f,
            centerY = 0.50f,
            radius = 280.dp,
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.5f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.40f),
                    ),
                ),
        )

        CardEditorial(
            data = data,
            palette = CardPalette.onColor(accent = Color(0.70f, 0.72f, 1.00f)),
        )
    }
}

@Composable
private fun Starfield() {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val rng = SeededRng(seed = MIDNIGHT_STAR_SEED)
        for (i in 0 until MIDNIGHT_STAR_COUNT) {
            val x = rng.nextDouble(0.0, size.width.toDouble()).toFloat()
            val y = rng.nextDouble(0.0, size.height.toDouble()).toFloat()
            val diameter = rng.nextDouble(0.5, 1.6).toFloat().dp.toPx()
            val alpha = rng.nextDouble(0.12, 0.70).toFloat()
            drawOval(
                color = Color.White.copy(alpha = alpha),
                topLeft = Offset(x, y),
                size = Size(diameter, diameter),
            )
        }
    }
}
