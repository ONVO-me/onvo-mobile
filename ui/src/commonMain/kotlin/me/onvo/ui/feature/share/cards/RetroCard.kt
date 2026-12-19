package me.onvo.ui.feature.share.cards

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.onvo.ui.common.autoDirection
import me.onvo.ui.common.tr
import me.onvo.ui.feature.share.CardChrome
import me.onvo.ui.feature.share.CardName
import me.onvo.ui.feature.share.ShareCardData
import me.onvo.ui.feature.share.ShareCardKind

private val RetroBg: Color = Color(0.94f, 0.46f, 0.22f) // burnt orange
private val RetroPaper: Color = Color(0.98f, 0.94f, 0.85f) // cream
private val RetroInk: Color = Color(0.18f, 0.12f, 0.08f) // espresso
private val RetroSun: Color = Color(0.98f, 0.80f, 0.35f) // warm yellow sun

/**
 * Retro (Plus) — bold 70s poster card with burnt-orange backdrop, offset yellow sun and
 * cream ring, squircle avatar, and chunky rounded typography. Mirrors iOS `RetroCard.swift`.
 */
@Composable
fun RetroCard(data: ShareCardData) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(RetroBg),
        contentAlignment = Alignment.Center,
    ) {
        // Offset retro sun + floating cream ring.
        Box(
            modifier = Modifier
                .offset(x = 120.dp, y = (-230).dp)
                .size(240.dp)
                .background(RetroSun, shape = CircleShape),
        )
        Box(
            modifier = Modifier
                .offset(x = (-130).dp, y = 210.dp)
                .size(90.dp)
                .border(6.dp, RetroPaper.copy(alpha = 0.60f), CircleShape),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 40.dp, horizontal = 30.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                CardChrome.Logo(tint = RetroPaper, height = 26.dp)
            }
            Spacer(modifier = Modifier.weight(1f))
            RetroPosterContent(data)
            Spacer(modifier = Modifier.weight(1f))
            Row(modifier = Modifier.fillMaxWidth()) {
                CardChrome.Footer(data = data, tint = RetroPaper)
            }
        }
    }
}

@Composable
private fun RetroPosterContent(data: ShareCardData) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(RetroPaper, shape = RoundedCornerShape(28.dp))
            .padding(24.dp),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        RetroSquircleAvatar(data)

        if (data.kind == ShareCardKind.Post) {
            if (data.hasQuestion) {
                Text(
                    text = data.question.orEmpty(),
                    modifier = Modifier
                        .background(RetroSun, shape = CircleShape)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    style = TextStyle(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.SansSerif,
                        color = RetroBg,
                    ).autoDirection(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = data.headline.orEmpty(),
                style = TextStyle(
                    fontSize = 27.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.SansSerif,
                    lineHeight = 33.sp,
                    color = RetroInk,
                ).autoDirection(),
                maxLines = 6,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            val headline = data.headline
            if (!headline.isNullOrEmpty()) {
                Text(
                    text = headline,
                    style = TextStyle(
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.SansSerif,
                        lineHeight = 26.sp,
                        color = RetroInk,
                    ).autoDirection(),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CardName(
                data = data,
                sizeSp = 17f,
                color = RetroInk,
                sealColor = RetroBg,
            )
            Text(
                text = data.handle,
                style = TextStyle(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.SansSerif,
                    color = RetroInk.copy(alpha = 0.60f),
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (data.kind == ShareCardKind.Profile) {
            Text(
                text = tr("share.cardCta"),
                modifier = Modifier
                    .background(RetroInk, shape = CircleShape)
                    .padding(horizontal = 20.dp, vertical = 11.dp),
                style = TextStyle(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.SansSerif,
                    color = RetroPaper,
                ),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun RetroSquircleAvatar(data: ShareCardData) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = Modifier
            .size(80.dp)
            .clip(shape)
            .border(2.5.dp, RetroInk, shape),
        contentAlignment = Alignment.Center,
    ) {
        val img = data.avatar
        if (img != null) {
            Image(
                bitmap = img,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(RetroBg),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = data.initial,
                    style = TextStyle(
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.SansSerif,
                        color = RetroPaper,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}
