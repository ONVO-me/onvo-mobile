package me.onvo.feature.share.card

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoShape
import me.onvo.feature.share.card.ShareCardData.Kind

/** Near black with two lemon lights and one large quote. */
@Composable
internal fun NoirCard(data: ShareCardData) {
    Column(
        Modifier
            .fillMaxSize()
            .background(OnvoColors.Ink)
            .glow(OnvoColors.Lemon.copy(alpha = 0.26f), 1f, 0f, 380.dp)
            .glow(OnvoColors.Lemon.copy(alpha = 0.12f), 0f, 1f, 320.dp)
            .padding(horizontal = 30.dp, vertical = 46.dp),
    ) {
        CardLogo(Color.White)
        Spacer(Modifier.weight(1f))
        CardQuote(data, CardPalette.scene(), OnvoColors.Lemon)
        Spacer(Modifier.weight(1f))
        CardFooter(data, Color.White.copy(alpha = 0.7f))
    }
}

/** Black ink on paper, without any color. */
@Composable
internal fun MonoCard(data: ShareCardData) {
    Column(Modifier.fillMaxSize().background(Color(0xFFFAFAF8)).padding(40.dp)) {
        CardLogo(Color.Black, height = 20.dp)
        Spacer(Modifier.weight(1f))
        CardQuote(data, CardPalette.Mono, Color.Black, weight = FontWeight.ExtraBold, size = 26f)
        Spacer(Modifier.weight(1f))
        Box(
            Modifier
                .padding(bottom = 14.dp)
                .fillMaxWidth()
                .height(2.dp)
                .background(Color.Black),
        )
        CardFooter(data, Color.Black)
    }
}

/** Light paper, a short lemon bar, nothing else. */
@Composable
internal fun MinimalCard(data: ShareCardData) {
    Column(Modifier.fillMaxSize().background(OnvoColors.Light.card).padding(38.dp)) {
        CardLogo(CardPalette.InkText, height = 20.dp)
        Spacer(Modifier.weight(1f))
        Box(Modifier.padding(bottom = 20.dp).size(52.dp, 8.dp).background(OnvoColors.Lemon, OnvoShape.pill))
        if (data.kind == Kind.Profile) {
            CardQuote(data, CardPalette.Light, Color.Transparent, size = 22f)
        } else {
            CardThread(data, CardPalette.Light)
        }
        Spacer(Modifier.weight(1f))
        CardFooter(data, CardPalette.Quiet)
    }
}

/** The classic: a white card on lemon. */
@Composable
internal fun ContainerCard(data: ShareCardData) {
    val shape = RoundedCornerShape(30.dp)
    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(OnvoColors.Lemon, Color(0xFFA6E02F))))
            .glow(Color.White.copy(alpha = 0.4f), 0.5f, 0.02f, 320.dp)
            .padding(horizontal = 28.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CardLogo(CardPalette.InkText)
        Spacer(Modifier.weight(1f))
        Box(
            Modifier
                .shadow(22.dp, shape, ambientColor = CardPalette.InkText, spotColor = CardPalette.InkText)
                .background(Color.White, shape)
                .padding(26.dp),
        ) {
            if (data.kind == Kind.Profile) CardIdentity(data, CardPalette.Light) else CardThread(data, CardPalette.Light)
        }
        Spacer(Modifier.weight(1f))
        CardFooter(data, CardPalette.InkText)
    }
}

/** The question and the answer as a chat. */
@Composable
internal fun BubbleCard(data: ShareCardData) {
    Column(Modifier.fillMaxSize().background(Color(0xFFE9EDE2)).padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        CardLogo(CardPalette.InkText, Modifier.align(Alignment.Start), 20.dp)
        Spacer(Modifier.weight(1f))
        if (data.kind == Kind.Profile) CardIdentity(data, CardPalette.Light) else Chat(data)
        Spacer(Modifier.weight(1f))
        CardFooter(data, CardPalette.Quiet)
    }
}

@Composable
private fun Chat(data: ShareCardData) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
        if (data.question != null) {
            Row(Modifier.padding(end = 32.dp), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
                CardGuestAvatar(data, 30.dp)
                Bubble(data.question, if (data.kind == Kind.Question) 10 else 5, Color.White, Modifier.weight(1f, fill = false))
            }
        }
        if (data.headline != null) {
            Row(Modifier.align(Alignment.End).padding(start = 32.dp), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
                Bubble(data.headline, 8, OnvoColors.Lemon, Modifier.weight(1f, fill = false))
                CardAvatar(data, CardPalette.Light, 30.dp)
            }
        }
        NameLine(data, CardPalette.Light, 13f, 12f, Modifier.align(Alignment.End))
    }
}

@Composable
private fun Bubble(
    text: String,
    lines: Int,
    color: Color,
    modifier: Modifier,
) = CardText(
    text,
    16f,
    CardPalette.InkText,
    modifier.background(color, OnvoShape.bubble).padding(horizontal = 15.dp, vertical = 11.dp),
    maxLines = lines,
    lineHeight = 1.34f,
)
