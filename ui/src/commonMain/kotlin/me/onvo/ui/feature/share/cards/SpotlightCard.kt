package me.onvo.ui.feature.share.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import me.onvo.ui.feature.share.CardChrome
import me.onvo.ui.feature.share.CardPalette
import me.onvo.ui.feature.share.CardPortrait
import me.onvo.ui.feature.share.ShareCardData
import me.onvo.ui.feature.share.SoftGlow

/**
 * Spotlight (free) — dark stage lit by a warm-white feathered pool of light over a
 * centred portrait composition. Mirrors iOS `SpotlightCard.swift`.
 */
@Composable
fun SpotlightCard(data: ShareCardData) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0.11f, 0.11f, 0.14f),
                        Color(0.02f, 0.02f, 0.04f),
                    ),
                ),
            ),
    ) {
        SoftGlow(
            color = Color(0.98f, 0.93f, 0.80f).copy(alpha = 0.20f),
            centerX = 0.50f,
            centerY = 0.34f,
            radius = 300.dp,
        )
        SoftGlow(
            color = Color.White.copy(alpha = 0.12f),
            centerX = 0.50f,
            centerY = 0.30f,
            radius = 150.dp,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 42.dp, horizontal = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CardChrome.Logo(tint = Color.White)
            Spacer(modifier = Modifier.weight(1f))
            CardPortrait(
                data = data,
                palette = CardPalette.onColor(accent = Color.White),
                avatarRing = Color.White.copy(alpha = 0.80f),
            )
            Spacer(modifier = Modifier.weight(1f))
            CardChrome.Footer(data = data, tint = Color.White.copy(alpha = 0.75f))
        }
    }
}
