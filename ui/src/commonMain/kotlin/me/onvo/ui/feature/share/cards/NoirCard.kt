package me.onvo.ui.feature.share.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.onvo.ui.common.autoDirection
import me.onvo.ui.feature.share.CardAvatar
import me.onvo.ui.feature.share.CardCTA
import me.onvo.ui.feature.share.CardChrome
import me.onvo.ui.feature.share.CardName
import me.onvo.ui.feature.share.CardPalette
import me.onvo.ui.feature.share.QuoteOpeningGlyph
import me.onvo.ui.feature.share.ShareCardBrand
import me.onvo.ui.feature.share.ShareCardData
import me.onvo.ui.feature.share.ShareCardKind
import me.onvo.ui.feature.share.SoftGlow

/**
 * Noir (free) — near-black editorial card with two brand radial glows and a large
 * quotation mark above the answer. Mirrors iOS `NoirCard.swift`.
 */
@Composable
fun NoirCard(data: ShareCardData) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0.05f, 0.05f, 0.07f)),
    ) {
        SoftGlow(
            color = ShareCardBrand.Brand.copy(alpha = 0.40f),
            centerX = 1f,
            centerY = 0f,
            radius = 380.dp,
        )
        SoftGlow(
            color = ShareCardBrand.GradientEnd.copy(alpha = 0.30f),
            centerX = 0f,
            centerY = 1f,
            radius = 320.dp,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 46.dp, horizontal = 30.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            CardChrome.Logo(tint = Color.White)
            Spacer(modifier = Modifier.weight(1f))
            if (data.kind == ShareCardKind.Post) {
                NoirPostContent(data)
            } else {
                NoirProfileContent(data)
            }
            Spacer(modifier = Modifier.weight(1f))
            CardChrome.Footer(data = data, tint = Color.White.copy(alpha = 0.60f))
        }
    }
}

@Composable
private fun NoirPostContent(data: ShareCardData) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start,
    ) {
        QuoteOpeningGlyph(size = 44.dp, color = ShareCardBrand.Brand)
        if (data.hasQuestion) {
            Text(
                text = data.question.orEmpty(),
                modifier = Modifier.padding(top = 8.dp),
                style = TextStyle(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 19.sp,
                    color = Color.White.copy(alpha = 0.55f),
                ).autoDirection(),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = data.headline.orEmpty(),
            modifier = Modifier.padding(top = 10.dp),
            style = TextStyle(
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.SansSerif,
                lineHeight = 30.sp,
                color = Color.White,
            ).autoDirection(),
            maxLines = 7,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            modifier = Modifier.padding(top = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CardAvatar(data = data, size = 36.dp)
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                CardName(
                    data = data,
                    sizeSp = 14f,
                    color = Color.White,
                    sealColor = ShareCardBrand.Brand,
                )
                Text(
                    text = data.handle,
                    style = TextStyle(
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.55f),
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun NoirProfileContent(data: ShareCardData) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CardAvatar(
            data = data,
            size = 84.dp,
            modifier = Modifier.border(4.dp, Color.White.copy(alpha = 0.20f), CircleShape),
        )
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            CardName(
                data = data,
                sizeSp = 24f,
                color = Color.White,
                sealColor = ShareCardBrand.Brand,
            )
            Text(
                text = data.handle,
                style = TextStyle(
                    fontSize = 15.sp,
                    color = Color.White.copy(alpha = 0.60f),
                ),
                maxLines = 1,
            )
        }
        val headline = data.headline
        if (!headline.isNullOrEmpty()) {
            Text(
                text = headline,
                style = TextStyle(
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    color = Color.White.copy(alpha = 0.85f),
                ).autoDirection(),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
        CardCTA(palette = CardPalette.Noir)
    }
}
