package me.onvo.ui.feature.share.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.onvo.ui.common.autoDirection
import me.onvo.ui.feature.share.CardAvatar
import me.onvo.ui.feature.share.CardCTA
import me.onvo.ui.feature.share.CardChrome
import me.onvo.ui.feature.share.CardName
import me.onvo.ui.feature.share.CardPalette
import me.onvo.ui.feature.share.QAConnectorBlock
import me.onvo.ui.feature.share.ShareCardBrand
import me.onvo.ui.feature.share.ShareCardData
import me.onvo.ui.feature.share.ShareCardKind

/**
 * Minimal (Plus) — clean light paper, left-aligned, short brand accent bar, flat
 * Q&A connector on the page. Mirrors iOS `MinimalCard.swift`.
 */
@Composable
fun MinimalCard(data: ShareCardData) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0.97f, 0.97f, 0.98f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(38.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            CardChrome.Logo(tint = ShareCardBrand.Brand, height = 20.dp)
            Spacer(modifier = Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .padding(bottom = 18.dp)
                    .width(44.dp)
                    .height(4.dp)
                    .background(ShareCardBrand.Brand, shape = RoundedCornerShape(2.dp)),
            )
            if (data.kind == ShareCardKind.Post) {
                QAConnectorBlock(data = data, palette = CardPalette.Minimal)
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CardAvatar(data = data, size = 76.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        CardName(
                            data = data,
                            sizeSp = 22f,
                            color = Color.Black,
                            sealColor = ShareCardBrand.Brand,
                        )
                        Text(
                            text = data.handle,
                            style = TextStyle(
                                fontSize = 14.sp,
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
                            ).autoDirection(),
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    CardCTA(palette = CardPalette.Minimal)
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            CardChrome.Footer(data = data, tint = Color(0.50f, 0.50f, 0.50f))
        }
    }
}
