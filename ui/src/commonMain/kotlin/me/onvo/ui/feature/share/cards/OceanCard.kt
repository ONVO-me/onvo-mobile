package me.onvo.ui.feature.share.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import me.onvo.ui.feature.share.CardEditorial
import me.onvo.ui.feature.share.CardPalette
import me.onvo.ui.feature.share.ShareCardData
import me.onvo.ui.feature.share.SoftGlow

/**
 * Ocean (free) — deep teal-to-navy water with cyan surface light pouring down from above
 * and open-water editorial typography. Mirrors iOS `OceanCard.swift`.
 */
@Composable
fun OceanCard(data: ShareCardData) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0.03f, 0.20f, 0.32f),
                        Color(0.02f, 0.09f, 0.20f),
                    ),
                ),
            ),
    ) {
        SoftGlow(
            color = Color(0.35f, 0.85f, 0.92f).copy(alpha = 0.34f),
            centerX = 0.50f,
            centerY = -0.04f,
            radius = 360.dp,
        )
        SoftGlow(
            color = Color(0.20f, 0.55f, 0.85f).copy(alpha = 0.30f),
            centerX = 0.88f,
            centerY = 0.32f,
            radius = 300.dp,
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
            palette = CardPalette.onColor(accent = Color(0.45f, 0.88f, 0.95f)),
        )
    }
}
