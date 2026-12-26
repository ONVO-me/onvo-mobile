package me.onvo.feature.share.card

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import kotlin.random.Random

private val shade = Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.45f))

/** A deep indigo night with a cool glow and a few faint stars. */
@Composable
internal fun MidnightCard(data: ShareCardData) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(Color(0xFF0D0D29), Color(0xFF1C1440))))
            .drawBehind { stars() }
            .glow(Color(0xFF6B70FA).copy(alpha = 0.32f), 0.82f, 0.12f, 300.dp)
            .glow(Color(0xFF8C59D9).copy(alpha = 0.22f), 0.18f, 0.5f, 280.dp)
            .background(shade),
    ) { CardScene(data, CardPalette.scene(accent = Color(0xFFB3B8FF))) }
}

/** The same stars every time, so that the export looks like the preview. */
private fun DrawScope.stars() {
    val random = Random(42)
    repeat(58) {
        val at = Offset(random.nextFloat() * size.width, random.nextFloat() * size.height)
        val radius = random.between(0.25f, 0.8f).dp.toPx()
        drawCircle(Color.White.copy(alpha = random.between(0.12f, 0.7f)), radius, at)
    }
}

/** Cool light that falls through deep water. */
@Composable
internal fun OceanCard(data: ShareCardData) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF083352), Color(0xFF051733))))
            .glow(Color(0xFF59D9EB).copy(alpha = 0.34f), 0.5f, -0.04f, 360.dp)
            .glow(Color(0xFF338CD9).copy(alpha = 0.30f), 0.88f, 0.32f, 300.dp)
            .background(shade),
    ) { CardScene(data, CardPalette.scene(accent = Color(0xFF73E0F2))) }
}

/** A dark stage with one soft pool of light. */
@Composable
internal fun SpotlightCard(data: ShareCardData) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF1C1C24), Color(0xFF05050A))))
            .glow(Color(0xFFFAEDCC).copy(alpha = 0.20f), 0.5f, 0.34f, 300.dp)
            .glow(Color.White.copy(alpha = 0.12f), 0.5f, 0.30f, 150.dp),
    ) { CardPortrait(data, CardPalette.scene(accent = Color.White, onAccent = Color.Black)) }
}

/** A polar night under a curtain of light. */
@Composable
internal fun AuroraCard(data: ShareCardData) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(0f to Color(0xFF050814), 0.5f to Color(0xFF0A122B), 1f to Color(0xFF050812)))
            .drawBehind { curtain() }
            .glow(Color(0xFF33B8A3).copy(alpha = 0.14f), 0.5f, 0.94f, 300.dp)
            .background(shade),
    ) { CardScene(data, CardPalette.scene(accent = Color(0xFF85F2CC))) }
}

private val polar = listOf(Color(0xFF47F58F), Color(0xFF33E6BD), Color(0xFF4DD1F5), Color(0xFF7A9EFF), Color(0xFFA87AFA))

private fun DrawScope.curtain() {
    val top = 50.dp.toPx()
    val height = 240.dp.toPx()
    // One wide wash, soft at both ends: slices of the same gradient that fade in and out.
    val slices = 48
    repeat(slices) { slice ->
        val part = (slice + 0.5f) / slices
        val strength = 0.42f * minOf(1f, minOf(part, 1 - part) * 3f)
        drawRect(
            Brush.horizontalGradient(polar.map { it.copy(alpha = strength) }),
            Offset(0f, top + height * slice / slices),
            Size(size.width, height / slices + 1f),
            blendMode = BlendMode.Screen,
        )
    }
    val random = Random(9)
    val columns = 16
    repeat(columns) { column ->
        val part = column / (columns - 1f)
        val width = random.between(24f, 54f).dp.toPx()
        val x = size.width * (0.03f + 0.94f * part) + random.between(-12f, 12f).dp.toPx()
        val from = size.height * random.between(0.01f, 0.10f)
        val to = size.height * random.between(0.42f, 0.58f)
        val color = polar[minOf(polar.lastIndex, (part * polar.size).toInt())].copy(alpha = random.between(0.09f, 0.20f))
        drawRoundRect(
            Brush.verticalGradient(0f to Color.Transparent, 0.78f to color, 1f to Color.Transparent, startY = from, endY = to),
            Offset(x - width / 2, from),
            Size(width, to - from),
            CornerRadius(width / 2),
            blendMode = BlendMode.Plus,
        )
    }
}

/** A clean dusk sky, just after the sun is gone. */
@Composable
internal fun SunsetCard(data: ShareCardData) {
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0.00f to Color(0xFF17123D),
                    0.34f to Color(0xFF3D1C57),
                    0.60f to Color(0xFF872B66),
                    0.80f to Color(0xFFDE5C57),
                    0.92f to Color(0xFFFF8F4D),
                    1.00f to Color(0xFFFFBD70),
                ),
            ).glow(Color(0xFFFF9E66).copy(alpha = 0.5f), 0.5f, 1.06f, 520.dp)
            .glow(Color(0xFFFFD18C).copy(alpha = 0.55f), 0.5f, 1.06f, 280.dp)
            .drawBehind { haze() }
            .background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.28f), 0.5f to Color.Transparent))
            .background(Brush.verticalGradient(0.85f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.32f))),
    ) { CardPortrait(data, CardPalette.scene(accent = Color(0xFFFFBD80))) }
}

/** Three thin bands of warm light near the horizon. */
private fun DrawScope.haze() {
    for ((y, height, alpha) in listOf(Triple(0.71f, 12f, 0.14f), Triple(0.80f, 15f, 0.18f), Triple(0.89f, 20f, 0.15f))) {
        val center = Offset(size.width / 2, size.height * y)
        val tall = height.dp.toPx()
        drawOval(
            Brush.radialGradient(listOf(Color(0xFFFFDB9E).copy(alpha = alpha), Color.Transparent), center, size.width * 0.52f),
            Offset(-20.dp.toPx(), center.y - tall / 2),
            Size(size.width + 40.dp.toPx(), tall),
            blendMode = BlendMode.Screen,
        )
    }
}

private fun Random.between(
    from: Float,
    to: Float,
): Float = from + nextFloat() * (to - from)
