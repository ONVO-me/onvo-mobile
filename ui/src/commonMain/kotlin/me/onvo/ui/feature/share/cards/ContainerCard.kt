package me.onvo.ui.feature.share.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import me.onvo.ui.feature.share.CardChrome
import me.onvo.ui.feature.share.CardPalette
import me.onvo.ui.feature.share.ProfileIdentityBlock
import me.onvo.ui.feature.share.QAConnectorBlock
import me.onvo.ui.feature.share.ShareCardBrand
import me.onvo.ui.feature.share.ShareCardData
import me.onvo.ui.feature.share.ShareCardKind
import me.onvo.ui.feature.share.SoftGlow

/**
 * Container / Classic (free) — white content card floating on onvo's brand-purple sky.
 * Mirrors iOS `ContainerCard.swift`.
 */
@Composable
fun ContainerCard(data: ShareCardData) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        ShareCardBrand.GradientStart,
                        ShareCardBrand.GradientEnd,
                    ),
                    start = Offset.Zero,
                    end = Offset.Infinite,
                ),
            ),
    ) {
        SoftGlow(
            color = Color.White.copy(alpha = 0.16f),
            centerX = 0.5f,
            centerY = 0.02f,
            radius = 320.dp,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 40.dp, horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CardChrome.Logo(tint = Color.White)
            Spacer(modifier = Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(
                        elevation = 26.dp,
                        shape = RoundedCornerShape(30.dp),
                        ambientColor = Color.Black.copy(alpha = 0.22f),
                        spotColor = Color.Black.copy(alpha = 0.22f),
                    )
                    .background(Color.White, shape = RoundedCornerShape(30.dp))
                    .padding(26.dp),
            ) {
                if (data.kind == ShareCardKind.Post) {
                    QAConnectorBlock(data = data, palette = CardPalette.LightSurface)
                } else {
                    ProfileIdentityBlock(data = data, palette = CardPalette.LightSurface)
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            CardChrome.Footer(data = data, tint = Color.White.copy(alpha = 0.90f))
        }
    }
}
