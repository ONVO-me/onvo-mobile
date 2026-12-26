package me.onvo.feature.share.card

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr

/** The quiet line above the large text. Whoever sent a question is never named. */
@Composable
private fun ShareCardData.context(): String? = if (kind == ShareCardData.Kind.Question) tr("guest.name") else question

/** The question and the answer as a short thread, with the faces of both. */
@Composable
internal fun CardThread(
    data: ShareCardData,
    palette: CardPalette,
    modifier: Modifier = Modifier,
) {
    val isQuestion = data.kind == ShareCardData.Kind.Question
    Column(modifier.fillMaxWidth()) {
        if (data.question != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CardGuestAvatar(data)
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    CardText(tr("guest.name"), 12f, palette.secondary, weight = FontWeight.SemiBold)
                    CardText(
                        data.question,
                        if (isQuestion) 20f else 15f,
                        palette.text,
                        weight = if (isQuestion) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = if (isQuestion) 9 else 4,
                    )
                }
            }
            Box(Modifier.padding(start = 15.dp, top = 4.dp, bottom = 4.dp).size(2.dp, 14.dp).background(palette.connector))
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = if (data.headline == null) Alignment.CenterVertically else Alignment.Top,
        ) {
            CardAvatar(data, palette, 32.dp)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                NameLine(data, palette, 15f, 13f)
                if (data.headline != null) CardText(data.headline, 16f, palette.text, maxLines = 8, lineHeight = 1.4f)
            }
        }
    }
}

/** The name gets the room it needs, the handle the rest. */
@Composable
internal fun NameLine(
    data: ShareCardData,
    palette: CardPalette,
    name: Float,
    handle: Float,
    modifier: Modifier = Modifier,
) = Row(modifier, Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
    CardName(data, palette, name, Modifier.weight(1f, fill = false))
    if (data.name.length + data.handle.length < 26) CardHandle(data, palette, size = handle)
}

/** The person in the middle: face, name, bio and the invitation to ask. */
@Composable
internal fun CardIdentity(
    data: ShareCardData,
    palette: CardPalette,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        CardAvatar(data, palette, 104.dp, ring = 4.dp)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            CardName(data, palette, 22f)
            CardHandle(data, palette, size = 15f)
        }
        if (data.headline != null) CardText(data.headline, 15f, palette.text, maxLines = 4, align = TextAlign.Center)
        CardCall(palette)
    }
}

/** Everything from the leading edge, with one large text. For Noir and Mono. */
@Composable
internal fun CardQuote(
    data: ShareCardData,
    palette: CardPalette,
    mark: Color,
    modifier: Modifier = Modifier,
    weight: FontWeight = FontWeight.Bold,
    size: Float = 24f,
) {
    if (data.kind == ShareCardData.Kind.Profile) {
        Column(modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
            CardAvatar(data, palette, 88.dp, ring = 2.dp)
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                CardName(data, palette, size)
                CardHandle(data, palette, size = 15f)
            }
            if (data.headline != null) CardText(data.headline, 15f, palette.text, maxLines = 4, lineHeight = 1.4f)
            CardCall(palette)
        }
        return
    }
    Column(modifier.fillMaxWidth()) {
        Icon(OnvoIcon.Quote, null, isSolid = true, size = 44.dp, tint = mark)
        data.context()?.let { CardText(it, 14f, palette.secondary, Modifier.padding(top = 10.dp), maxLines = 3) }
        data.lead?.let { CardText(it, size, palette.text, Modifier.padding(top = 10.dp), weight, maxLines = 7) }
        Row(Modifier.padding(top = 22.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            CardAvatar(data, palette, 38.dp)
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                CardName(data, palette, 15f)
                CardHandle(data, palette, size = 12f)
            }
        }
    }
}

/** Logo above, content in the middle and address below, straight on a dark scene. */
@Composable
internal fun CardScene(
    data: ShareCardData,
    palette: CardPalette,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 46.dp)) {
        CardLogo(Color.White)
        Spacer(Modifier.weight(1f))
        if (data.kind == ShareCardData.Kind.Profile) CardIdentity(data, palette) else CardThread(data, palette)
        Spacer(Modifier.weight(1f))
        CardFooter(data, Color.White.copy(alpha = 0.8f))
    }
}

/** A person on a stage: everything centered, the answer below the face. */
@Composable
internal fun CardPortrait(
    data: ShareCardData,
    palette: CardPalette,
) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 30.dp, vertical = 44.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CardLogo(Color.White)
        Spacer(Modifier.weight(1f))
        if (data.kind == ShareCardData.Kind.Profile) CardIdentity(data, palette) else PortraitAnswer(data, palette)
        Spacer(Modifier.weight(1f))
        CardFooter(data, Color.White.copy(alpha = 0.85f))
    }
}

@Composable
private fun PortraitAnswer(
    data: ShareCardData,
    palette: CardPalette,
) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        CardAvatar(data, palette, 84.dp, Modifier.shadow(14.dp, CircleShape), ring = 3.dp)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            CardName(data, palette, 18f)
            CardHandle(data, palette)
        }
        data.context()?.let {
            CardText(it, 13f, palette.secondary, weight = FontWeight.SemiBold, maxLines = 3, align = TextAlign.Center)
        }
        data.lead?.let { CardText(it, 22f, palette.text, weight = FontWeight.Bold, maxLines = 6, align = TextAlign.Center) }
    }
}
