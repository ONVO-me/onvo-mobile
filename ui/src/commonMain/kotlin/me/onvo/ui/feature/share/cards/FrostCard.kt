package me.onvo.ui.feature.share.cards

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import me.onvo.ui.feature.share.CardChrome
import me.onvo.ui.feature.share.CardPalette
import me.onvo.ui.feature.share.ProfileIdentityBlock
import me.onvo.ui.feature.share.QAConnectorBlock
import me.onvo.ui.feature.share.ShareCardData
import me.onvo.ui.feature.share.ShareCardKind

private val FrostInk: Color = Color(0.12f, 0.16f, 0.24f)

private val FrostPalette: CardPalette = CardPalette(
    primaryText = FrostInk,
    secondaryText = FrostInk.copy(alpha = 0.55f),
    chipBackground = Color.White.copy(alpha = 0.70f),
    accent = Color(0.30f, 0.55f, 0.85f),
    avatarRing = Color.White,
    ctaText = Color.White,
    connector = FrostInk.copy(alpha = 0.25f),
)

private data class FrostFacet(
    val sizeDp: Float,
    val offsetXDp: Float,
    val offsetYDp: Float,
    val rotationDeg: Float,
    val opacity: Float,
)

private val FrostFacets = listOf(
    FrostFacet(150f, 120f, -230f, 18f, 0.50f),
    FrostFacet(90f, 150f, -120f, -12f, 0.35f),
    FrostFacet(170f, -130f, 240f, -20f, 0.45f),
    FrostFacet(80f, -150f, 130f, 15f, 0.30f),
)

/**
 * Frost (Plus) — icy 3-stop sky with 4 crystalline glass diamond facets and dark ink
 * type. Mirrors iOS `FrostCard.swift`.
 */
@Composable
fun FrostCard(data: ShareCardData) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0.88f, 0.93f, 0.99f),
                        Color(0.93f, 0.96f, 0.99f),
                        Color(0.83f, 0.91f, 0.97f),
                    ),
                    start = Offset.Zero,
                    end = Offset.Infinite,
                ),
            ),
    ) {
        FrostGlassFacets()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 44.dp, horizontal = 32.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            CardChrome.Logo(tint = FrostInk)
            Spacer(modifier = Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .padding(bottom = 18.dp)
                    .width(46.dp)
                    .height(4.dp)
                    .background(Color(0.35f, 0.60f, 0.85f), shape = CircleShape),
            )
            if (data.kind == ShareCardKind.Post) {
                QAConnectorBlock(data = data, palette = FrostPalette)
            } else {
                ProfileIdentityBlock(data = data, palette = FrostPalette)
            }
            Spacer(modifier = Modifier.weight(1f))
            CardChrome.Footer(data = data, tint = FrostInk.copy(alpha = 0.55f))
        }
    }
}

@Composable
private fun FrostGlassFacets() {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val strokeWidthPx = 1.dp.toPx()
        for (facet in FrostFacets) {
            val side = facet.sizeDp.dp.toPx()
            val cx = size.width / 2f + facet.offsetXDp.dp.toPx()
            val cy = size.height / 2f + facet.offsetYDp.dp.toPx()
            val half = side / 2f
            translate(left = cx - half, top = cy - half) {
                rotate(degrees = facet.rotationDeg, pivot = Offset(half, half)) {
                    val diamond = Path().apply {
                        moveTo(half, 0f)
                        lineTo(side, half)
                        lineTo(half, side)
                        lineTo(0f, half)
                        close()
                    }
                    drawPath(
                        path = diamond,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = facet.opacity),
                                Color.White.copy(alpha = facet.opacity * 0.20f),
                            ),
                            start = Offset.Zero,
                            end = Offset(side, side),
                        ),
                        style = Fill,
                    )
                    drawPath(
                        path = diamond,
                        color = Color.White.copy(alpha = 0.60f),
                        style = Stroke(width = strokeWidthPx),
                    )
                }
            }
        }
    }
}
