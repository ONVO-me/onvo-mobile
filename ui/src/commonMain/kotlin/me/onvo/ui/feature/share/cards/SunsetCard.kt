package me.onvo.ui.feature.share.cards

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import me.onvo.ui.feature.share.CardChrome
import me.onvo.ui.feature.share.CardPalette
import me.onvo.ui.feature.share.CardPortrait
import me.onvo.ui.feature.share.ShareCardData
import me.onvo.ui.feature.share.SoftGlow

/**
 * Sunset (Plus) — 6-stop dusk sky gradient with twin horizon afterglows, screen-blended
 * horizon haze streaks, and centred portrait stage. Mirrors iOS `SunsetCard.swift`.
 */
@Composable
fun SunsetCard(data: ShareCardData) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0.00f to Color(0.09f, 0.07f, 0.24f),
                    0.34f to Color(0.24f, 0.11f, 0.34f),
                    0.60f to Color(0.53f, 0.17f, 0.40f),
                    0.80f to Color(0.87f, 0.36f, 0.34f),
                    0.92f to Color(1.00f, 0.56f, 0.30f),
                    1.00f to Color(1.00f, 0.74f, 0.44f),
                ),
            ),
    ) {
        // Afterglow at the horizon: wide halo + tighter bright core.
        SoftGlow(
            color = Color(1.00f, 0.62f, 0.40f).copy(alpha = 0.50f),
            centerX = 0.5f,
            centerY = 1.06f,
            radius = 520.dp,
        )
        SoftGlow(
            color = Color(1.00f, 0.82f, 0.55f).copy(alpha = 0.55f),
            centerX = 0.5f,
            centerY = 1.06f,
            radius = 280.dp,
        )

        HazeStreaks()

        // Gentle top & bottom scrims protect logo and footer legibility.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.00f to Color.Black.copy(alpha = 0.28f),
                        0.50f to Color.Transparent,
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.85f to Color.Transparent,
                        1.00f to Color.Black.copy(alpha = 0.22f),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 44.dp, horizontal = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CardChrome.Logo(tint = Color.White)
            Spacer(modifier = Modifier.weight(1f))
            CardPortrait(
                data = data,
                palette = CardPalette.onColor(accent = Color(1.00f, 0.74f, 0.50f)),
            )
            Spacer(modifier = Modifier.weight(1f))
            CardChrome.Footer(data = data, tint = Color.White.copy(alpha = 0.85f))
        }
    }
}

private data class HazeBand(
    val yFraction: Float,
    val heightDp: Float,
    val alpha: Float,
)

private val SunsetHazeBands = listOf(
    HazeBand(0.71f, 12f, 0.14f),
    HazeBand(0.80f, 15f, 0.18f),
    HazeBand(0.89f, 20f, 0.15f),
)

@Composable
private fun HazeStreaks() {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val marginPx = 20.dp.toPx()
        for (band in SunsetHazeBands) {
            val top = size.height * band.yFraction
            val h = band.heightDp.dp.toPx()
            val w = size.width + marginPx * 2f
            val center = Offset(size.width / 2f, top + h / 2f)
            val radius = (size.width * 0.52f).coerceAtLeast(1f)
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(1.00f, 0.86f, 0.62f).copy(alpha = band.alpha),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = radius,
                ),
                topLeft = Offset(-marginPx, top),
                size = Size(w, h),
                blendMode = BlendMode.Screen,
            )
        }
    }
}
