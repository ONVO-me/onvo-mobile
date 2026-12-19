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
import androidx.compose.foundation.layout.height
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
import me.onvo.ui.feature.share.ShareCardData
import me.onvo.ui.feature.share.ShareCardKind

/**
 * Mono (free) — ink on paper. Pure black-and-white typographic editorial quote in
 * heavy serif with a 2 dp black rule above the footer. Mirrors iOS `MonoCard.swift`.
 */
@Composable
fun MonoCard(data: ShareCardData) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0.98f, 0.98f, 0.97f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(40.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            CardChrome.Logo(tint = Color.Black, height = 20.dp)
            Spacer(modifier = Modifier.weight(1f))
            if (data.kind == ShareCardKind.Post) {
                MonoPostContent(data)
            } else {
                MonoProfileContent(data)
            }
            Spacer(modifier = Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp)
                    .height(2.dp)
                    .background(Color.Black),
            )
            CardChrome.Footer(data = data, tint = Color.Black)
        }
    }
}

@Composable
private fun MonoPostContent(data: ShareCardData) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start,
    ) {
        QuoteOpeningGlyph(size = 52.dp, color = Color.Black)
        if (data.hasQuestion) {
            Text(
                text = data.question.orEmpty(),
                modifier = Modifier.padding(top = 6.dp),
                style = TextStyle(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 19.sp,
                    color = Color(0.45f, 0.45f, 0.45f),
                ).autoDirection(),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = data.headline.orEmpty(),
            modifier = Modifier.padding(top = 10.dp),
            style = TextStyle(
                fontSize = 26.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Serif,
                lineHeight = 33.sp,
                color = Color.Black,
            ).autoDirection(),
            maxLines = 7,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            modifier = Modifier.padding(top = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CardAvatar(
                data = data,
                size = 38.dp,
                modifier = Modifier.border(1.5.dp, Color.Black, CircleShape),
            )
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                CardName(
                    data = data,
                    sizeSp = 15f,
                    color = Color.Black,
                    sealColor = Color.Black,
                )
                Text(
                    text = data.handle,
                    style = TextStyle(
                        fontSize = 12.sp,
                        color = Color(0.50f, 0.50f, 0.50f),
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun MonoProfileContent(data: ShareCardData) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CardAvatar(
            data = data,
            size = 88.dp,
            modifier = Modifier.border(2.dp, Color.Black, CircleShape),
        )
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            CardName(
                data = data,
                sizeSp = 26f,
                color = Color.Black,
                sealColor = Color.Black,
            )
            Text(
                text = data.handle,
                style = TextStyle(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0.50f, 0.50f, 0.50f),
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
                    fontFamily = FontFamily.Serif,
                    lineHeight = 21.sp,
                    color = Color(0.20f, 0.20f, 0.20f),
                ).autoDirection(),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
        CardCTA(palette = CardPalette.Mono)
    }
}
