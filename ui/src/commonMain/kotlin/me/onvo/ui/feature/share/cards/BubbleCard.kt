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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.onvo.ui.common.autoDirection
import me.onvo.ui.feature.share.CardAvatar
import me.onvo.ui.feature.share.CardCTA
import me.onvo.ui.feature.share.CardChrome
import me.onvo.ui.feature.share.CardGuestAvatar
import me.onvo.ui.feature.share.CardName
import me.onvo.ui.feature.share.CardPalette
import me.onvo.ui.feature.share.ShareCardBrand
import me.onvo.ui.feature.share.ShareCardData
import me.onvo.ui.feature.share.ShareCardKind

/**
 * Bubble / Chat (Plus) — Q&A styled as a chat conversation: guest question in a white
 * bubble on the leading side and author's answer in a brand bubble on the trailing side.
 * Mirrors iOS `BubbleCard.swift`.
 */
@Composable
fun BubbleCard(data: ShareCardData) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0.93f, 0.94f, 0.97f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                CardChrome.Logo(tint = ShareCardBrand.Brand, height = 20.dp)
            }
            Spacer(modifier = Modifier.weight(1f))
            if (data.kind == ShareCardKind.Post) {
                BubblePostContent(data)
            } else {
                BubbleProfileContent(data)
            }
            Spacer(modifier = Modifier.weight(1f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                CardChrome.Footer(data = data, tint = Color(0.50f, 0.50f, 0.50f))
            }
        }
    }
}

@Composable
private fun BubblePostContent(data: ShareCardData) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (data.hasQuestion) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CardGuestAvatar(data = data, size = 30.dp)
                Text(
                    text = data.question.orEmpty(),
                    modifier = Modifier
                        .widthIn(max = 240.dp)
                        .background(Color.White, shape = RoundedCornerShape(20.dp))
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    style = TextStyle(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 20.sp,
                        color = Color.Black,
                    ).autoDirection(),
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.weight(1f))
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = data.headline.orEmpty(),
                modifier = Modifier
                    .widthIn(max = 240.dp)
                    .background(ShareCardBrand.Brand, shape = RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                style = TextStyle(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 20.sp,
                    color = Color.White,
                ).autoDirection(),
                maxLines = 8,
                overflow = TextOverflow.Ellipsis,
            )
            CardAvatar(data = data, size = 30.dp)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CardName(
                data = data,
                sizeSp = 13f,
                color = Color(0.25f, 0.25f, 0.25f),
                sealColor = ShareCardBrand.Brand,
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

@Composable
private fun BubbleProfileContent(data: ShareCardData) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CardAvatar(
            data = data,
            size = 104.dp,
            modifier = Modifier.border(4.dp, Color.White, CircleShape),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            CardName(
                data = data,
                sizeSp = 22f,
                color = Color.Black,
                sealColor = ShareCardBrand.Brand,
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
                    lineHeight = 20.sp,
                    color = Color(0.20f, 0.20f, 0.20f),
                    textAlign = TextAlign.Center,
                ).autoDirection(),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
        CardCTA(palette = CardPalette.LightSurface)
    }
}
