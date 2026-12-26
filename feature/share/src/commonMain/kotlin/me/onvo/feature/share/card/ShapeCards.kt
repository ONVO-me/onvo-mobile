package me.onvo.feature.share.card

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.feature.share.card.ShareCardData.Kind

private val iceInk = Color(0xFF1F293D)

/** A pale icy sky with a few clear facets. */
@Composable
internal fun FrostCard(data: ShareCardData) {
    val palette =
        CardPalette(
            text = iceInk,
            secondary = iceInk.copy(alpha = 0.72f),
            accent = Color(0xFF2B66AD),
            onAccent = Color.White,
            ring = Color.White,
            connector = iceInk.copy(alpha = 0.25f),
        )
    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(Color(0xFFE0EDFC), Color(0xFFEDF5FC), Color(0xFFD4E8F7))))
            .drawBehind {
                facet(150f, 120f, -230f, 18f, 0.5f)
                facet(90f, 150f, -120f, -12f, 0.35f)
                facet(170f, -130f, 240f, -20f, 0.45f)
                facet(80f, -150f, 130f, 15f, 0.3f)
            }.padding(horizontal = 32.dp, vertical = 44.dp),
    ) {
        CardLogo(iceInk)
        Spacer(Modifier.weight(1f))
        if (data.kind == Kind.Profile) {
            CardIdentity(data, palette)
        } else {
            Box(Modifier.padding(bottom = 18.dp).size(46.dp, 4.dp).background(palette.accent, OnvoShape.pill))
            CardThread(data, palette)
        }
        Spacer(Modifier.weight(1f))
        CardFooter(data, palette.secondary)
    }
}

/** A clear diamond. [x] and [y] count from the middle of the card. */
private fun DrawScope.facet(
    side: Float,
    x: Float,
    y: Float,
    degrees: Float,
    strength: Float,
) {
    val half = side.dp.toPx() / 2
    val middle = center + Offset(x.dp.toPx(), y.dp.toPx())
    val path =
        Path().apply {
            moveTo(middle.x, middle.y - half)
            lineTo(middle.x + half, middle.y)
            lineTo(middle.x, middle.y + half)
            lineTo(middle.x - half, middle.y)
            close()
        }
    val fill =
        Brush.linearGradient(
            listOf(Color.White.copy(alpha = strength), Color.White.copy(alpha = strength * 0.2f)),
            middle - Offset(half, half),
            middle + Offset(half, half),
        )
    rotate(degrees, middle) {
        drawPath(path, fill)
        drawPath(path, Color.White.copy(alpha = 0.6f), style = Stroke(1.dp.toPx()))
    }
}

private val orange = Color(0xFFF07538)
private val cream = Color(0xFFFAF0D9)
private val espresso = Color(0xFF2E1F14)
private val sun = Color(0xFFFACC59)

/** A loud poster from the seventies. */
@Composable
internal fun RetroCard(data: ShareCardData) {
    Column(
        Modifier
            .fillMaxSize()
            .background(orange)
            .drawBehind {
                drawCircle(sun, 120.dp.toPx(), center + Offset(120.dp.toPx(), -230.dp.toPx()))
                drawCircle(
                    cream.copy(alpha = 0.6f),
                    42.dp.toPx(),
                    center + Offset(-130.dp.toPx(), 210.dp.toPx()),
                    style = Stroke(6.dp.toPx()),
                )
            }.padding(horizontal = 30.dp, vertical = 40.dp),
    ) {
        CardLogo(cream, height = 26.dp)
        Spacer(Modifier.weight(1f))
        Poster(data)
        Spacer(Modifier.weight(1f))
        CardFooter(data, espresso)
    }
}

@Composable
private fun Poster(data: ShareCardData) {
    val palette = CardPalette(espresso, espresso.copy(alpha = 0.7f), espresso, cream, espresso, espresso.copy(alpha = 0.3f))
    val isProfile = data.kind == Kind.Profile
    Column(
        Modifier.fillMaxWidth().background(cream, RoundedCornerShape(28.dp)).padding(24.dp),
        Arrangement.spacedBy(16.dp),
    ) {
        CardAvatar(data, palette, 80.dp, ring = 2.5.dp, shape = RoundedCornerShape(22.dp))
        val context = if (data.kind == Kind.Question) tr("guest.name") else data.question
        if (!isProfile && context != null) {
            CardText(
                context,
                13f,
                espresso,
                Modifier.background(sun, RoundedCornerShape(16.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
                FontWeight.Bold,
                maxLines = 2,
            )
        }
        data.lead?.let {
            CardText(it, if (isProfile) 20f else 26f, espresso, weight = FontWeight.ExtraBold, maxLines = if (isProfile) 4 else 6)
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            CardName(data, palette, 17f)
            CardHandle(data, palette)
        }
        if (isProfile) CardCall(palette)
    }
}
