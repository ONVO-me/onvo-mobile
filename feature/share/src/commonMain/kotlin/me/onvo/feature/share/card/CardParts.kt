package me.onvo.feature.share.card

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import me.onvo.design.badges.BadgeSeal
import me.onvo.design.brand.OnvoWordmark
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.RemoteImage
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme

/** Text on a card. Cards are pictures, so it does not follow the text size of the phone. */
@Composable
internal fun CardText(
    text: String,
    size: Float,
    color: Color,
    modifier: Modifier = Modifier,
    weight: FontWeight = FontWeight.Medium,
    maxLines: Int = 1,
    lineHeight: Float = 1.24f,
    align: TextAlign = TextAlign.Start,
) = Text(
    text = text,
    modifier = modifier,
    color = color,
    maxLines = maxLines,
    overflow = TextOverflow.Ellipsis,
    style =
        TextStyle(
            fontFamily = OnvoTheme.type.body.fontFamily,
            fontWeight = weight,
            fontSize = size.sp,
            lineHeight = lineHeight.em,
            textAlign = align,
        ),
)

/** A soft light. [x] and [y] are parts of the width and the height, [radius] is in points of the card. */
internal fun Modifier.glow(
    color: Color,
    x: Float,
    y: Float,
    radius: Dp,
): Modifier = drawBehind {
    val center = Offset(size.width * x, size.height * y)
    drawRect(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center, radius.toPx()))
}

@Composable
internal fun CardLogo(
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 21.dp,
) = OnvoWordmark(modifier, height, color, label = null)

@Composable
internal fun CardFooter(
    data: ShareCardData,
    color: Color,
    modifier: Modifier = Modifier,
) = CardText(data.footer, 14f, color, modifier, FontWeight.SemiBold)

/** The photo of the author, or the first letter on the accent color. */
@Composable
internal fun CardAvatar(
    data: ShareCardData,
    palette: CardPalette,
    size: Dp,
    modifier: Modifier = Modifier,
    ring: Dp = 0.dp,
    shape: Shape = CircleShape,
) {
    Box(modifier.size(size).clip(shape), Alignment.Center) {
        RemoteImage(data.avatarUrl, label = null, Modifier.matchParentSize(), isCritical = true) {
            Box(Modifier.matchParentSize().background(palette.accent), Alignment.Center) {
                CardText(data.initial, size.value * 0.42f, palette.onAccent, weight = FontWeight.SemiBold)
            }
        }
        if (ring > 0.dp) Box(Modifier.matchParentSize().border(ring, palette.ring, shape))
    }
}

@Composable
internal fun CardGuestAvatar(
    data: ShareCardData,
    size: Dp = 32.dp,
) {
    Box(Modifier.size(size).clip(CircleShape), Alignment.Center) {
        RemoteImage(data.guestAvatarUrl, label = null, Modifier.matchParentSize(), isCritical = true) {
            Box(Modifier.matchParentSize().background(Color(0xFFE3E7DC)), Alignment.Center) {
                Icon(OnvoIcon.Incognito, null, size = size * 0.58f, tint = CardPalette.Quiet)
            }
        }
    }
}

/** The name with its seals in the accent of the card. */
@Composable
internal fun CardName(
    data: ShareCardData,
    palette: CardPalette,
    size: Float,
    modifier: Modifier = Modifier,
) {
    Row(modifier, Arrangement.spacedBy((size * 0.24f).dp), Alignment.CenterVertically) {
        CardText(data.name, size, palette.text, Modifier.weight(1f, fill = false), FontWeight.Bold)
        for (mark in data.marks) BadgeSeal(mark, size = (size * 0.9f).dp, seal = palette.accent, glyph = palette.onAccent)
    }
}

@Composable
internal fun CardHandle(
    data: ShareCardData,
    palette: CardPalette,
    modifier: Modifier = Modifier,
    size: Float = 14f,
) = CardText(data.handle, size, palette.secondary, modifier)

/** "Ask me anything", on the card of a profile. */
@Composable
internal fun CardCall(palette: CardPalette) = CardText(
    tr("share.cardCta"),
    15f,
    palette.onAccent,
    Modifier.background(palette.accent, OnvoShape.pill).padding(horizontal = 22.dp, vertical = 11.dp),
    FontWeight.SemiBold,
)
