package me.onvo.ui.feature.share.cards

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.dp
import me.onvo.ui.feature.share.CardEditorial
import me.onvo.ui.feature.share.CardPalette
import me.onvo.ui.feature.share.SeededRng
import me.onvo.ui.feature.share.ShareCardData
import me.onvo.ui.feature.share.SoftGlow

private val AuroraHues: List<Color> = listOf(
    Color(0.28f, 0.96f, 0.56f),
    Color(0.20f, 0.90f, 0.74f),
    Color(0.30f, 0.82f, 0.96f),
    Color(0.48f, 0.62f, 1.00f),
    Color(0.66f, 0.48f, 0.98f),
)

private const val AURORA_SEED: ULong = 9UL
private const val AURORA_STRIATION_COUNT: Int = 16

/**
 * Aurora (Plus) — deep polar night lit by a feathered ambient band and 16 deterministic
 * vertical striation columns (`SeededRng(9UL)`). Mirrors iOS `AuroraCard.swift`.
 */
@Composable
fun AuroraCard(data: ShareCardData) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0.0f to Color(0.02f, 0.03f, 0.08f),
                    0.5f to Color(0.04f, 0.07f, 0.17f),
                    1.0f to Color(0.02f, 0.03f, 0.07f),
                ),
            ),
    ) {
        AuroraCurtain()

        SoftGlow(
            color = Color(0.20f, 0.72f, 0.64f).copy(alpha = 0.14f),
            centerX = 0.5f,
            centerY = 0.94f,
            radius = 300.dp,
        )

        // Legibility scrim over the lower content.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.5f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.50f),
                    ),
                ),
        )

        CardEditorial(
            data = data,
            palette = CardPalette.onColor(accent = Color(0.52f, 0.95f, 0.80f)),
        )
    }
}

@Composable
private fun AuroraCurtain() {
    val screenLayerPaint = remember {
        Paint().apply { blendMode = BlendMode.Screen }
    }

    // Broad ambient glow (240 dp horizontal hue wash centered 150 dp above midpoint,
    // feathered vertically via DstIn) + 16 additive striation columns, each composited
    // into the polar-night backdrop with BlendMode.Screen.
    Canvas(modifier = Modifier.fillMaxSize()) {
        val bounds = Rect(Offset.Zero, size)

        // 1. Broad ambient glow layer (Screen).
        drawIntoCanvas { canvas ->
            canvas.saveLayer(bounds, screenLayerPaint)
            try {
                val bandHeight = 240.dp.toPx()
                val bandTop = (size.height - bandHeight) / 2f - 150.dp.toPx()
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = AuroraHues.map { it.copy(alpha = 0.50f) },
                    ),
                    topLeft = Offset(0f, bandTop),
                    size = Size(size.width, bandHeight),
                )
                drawRect(
                    brush = Brush.verticalGradient(
                        0.00f to Color.Transparent,
                        0.33f to Color.White,
                        0.67f to Color.White,
                        1.00f to Color.Transparent,
                        startY = bandTop,
                        endY = bandTop + bandHeight,
                    ),
                    topLeft = Offset(0f, bandTop),
                    size = Size(size.width, bandHeight),
                    blendMode = BlendMode.DstIn,
                )
            } finally {
                canvas.restore()
            }
        }

        // 2. 16 feathered vertical light columns (additive Plus inside Screen layer).
        drawIntoCanvas { canvas ->
            canvas.saveLayer(bounds, screenLayerPaint)
            try {
                val rng = SeededRng(seed = AURORA_SEED)
                for (i in 0 until AURORA_STRIATION_COUNT) {
                    val t = i.toFloat() / (AURORA_STRIATION_COUNT - 1).toFloat()
                    val x = size.width * (0.03f + 0.94f * t) + rng.nextFloat(-12f, 12f).dp.toPx()
                    val w = rng.nextFloat(24f, 54f).dp.toPx()
                    val topY = size.height * rng.nextFloat(0.01f, 0.10f)
                    val botY = size.height * rng.nextFloat(0.42f, 0.58f)
                    val alpha = rng.nextFloat(0.09f, 0.20f)
                    val hueIdx = (t * AuroraHues.size).toInt().coerceAtMost(AuroraHues.lastIndex)
                    val hue = AuroraHues[hueIdx]
                    val rectHeight = (botY - topY).coerceAtLeast(1f)
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            0.00f to Color.Transparent,
                            0.78f to hue.copy(alpha = alpha),
                            1.00f to Color.Transparent,
                            startY = topY,
                            endY = botY,
                        ),
                        topLeft = Offset(x - w / 2f, topY),
                        size = Size(w, rectHeight),
                        cornerRadius = CornerRadius(w / 2f, w / 2f),
                        blendMode = BlendMode.Plus,
                    )
                }
            } finally {
                canvas.restore()
            }
        }
    }
}
