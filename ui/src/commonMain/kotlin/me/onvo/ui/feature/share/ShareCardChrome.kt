package me.onvo.ui.feature.share

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import me.onvo.ui.common.OnvoWordmark
import me.onvo.ui.common.autoDirection
import me.onvo.ui.common.tr

/** Fixed card-canvas brand colors (independent of app light/dark theme for deterministic exports). */
internal object ShareCardBrand {
    val Brand: Color = Color(0xFF6D3DF5)
    val GradientStart: Color = Color(0xFF6D3DF5)
    val GradientEnd: Color = Color(0xFF4D2AA8)
}

/**
 * Per-template colour scheme so shared card atoms draw legibly on any backdrop.
 * Mirrors iOS `CardPalette` in `ShareCardChrome.swift`.
 */
@Immutable
data class CardPalette(
    val primaryText: Color,
    val secondaryText: Color,
    val chipBackground: Color,
    val accent: Color = ShareCardBrand.Brand,
    val avatarRing: Color = Color.White,
    val ctaText: Color = Color.White,
    val connector: Color = Color.Gray.copy(alpha = 0.4f),
) {
    companion object {
        val LightSurface: CardPalette = CardPalette(
            primaryText = Color.Black,
            secondaryText = gray(0.45f),
            chipBackground = gray(0.94f),
            connector = gray(0.78f),
        )

        val Minimal: CardPalette = CardPalette(
            primaryText = gray(0.08f),
            secondaryText = gray(0.50f),
            chipBackground = gray(0.91f),
            connector = gray(0.75f),
        )

        val Noir: CardPalette = CardPalette(
            primaryText = Color.White,
            secondaryText = Color.White.copy(alpha = 0.60f),
            chipBackground = Color.White.copy(alpha = 0.08f),
            accent = ShareCardBrand.Brand,
            avatarRing = Color.White.copy(alpha = 0.20f),
            connector = Color.White.copy(alpha = 0.25f),
        )

        val Glass: CardPalette = CardPalette(
            primaryText = Color.White,
            secondaryText = Color.White.copy(alpha = 0.78f),
            chipBackground = Color.White.copy(alpha = 0.16f),
            accent = Color.White,
            avatarRing = Color.White.copy(alpha = 0.55f),
            ctaText = ShareCardBrand.Brand,
            connector = Color.White.copy(alpha = 0.40f),
        )

        /** Pure monochrome (Mono) — no brand colour anywhere, ink on paper. */
        val Mono: CardPalette = CardPalette(
            primaryText = Color.Black,
            secondaryText = gray(0.50f),
            chipBackground = gray(0.93f),
            accent = Color.Black,
            avatarRing = Color.Black,
            ctaText = Color.White,
            connector = gray(0.80f),
        )

        /** White content laid directly on a dark/vivid gradient (no card). */
        val OnDark: CardPalette = CardPalette(
            primaryText = Color.White,
            secondaryText = Color.White.copy(alpha = 0.72f),
            chipBackground = Color.White.copy(alpha = 0.16f),
            accent = Color.White,
            avatarRing = Color.White.copy(alpha = 0.55f),
            ctaText = Color.Black,
            connector = Color.White.copy(alpha = 0.45f),
        )

        /** White-on-gradient with a per-template accent tint for seal, CTA, and rings. */
        fun onColor(
            accent: Color,
            ctaText: Color = Color.Black,
        ): CardPalette =
            CardPalette(
                primaryText = Color.White,
                secondaryText = Color.White.copy(alpha = 0.72f),
                chipBackground = Color.White.copy(alpha = 0.16f),
                accent = accent,
                avatarRing = Color.White.copy(alpha = 0.60f),
                ctaText = ctaText,
                connector = Color.White.copy(alpha = 0.40f),
            )

        private fun gray(white: Float): Color = Color(red = white, green = white, blue = white)
    }
}

/**
 * Deterministic xorshift64 PRNG matching iOS `SeededRNG` in `AuroraCard.swift` and
 * `MidnightCard.swift` bit-for-bit, deduplicated into one shared utility.
 */
class SeededRng(
    seed: ULong,
) {
    private var state: ULong = seed * 2685821657736338717UL + 1UL

    fun nextULong(): ULong {
        state = state xor (state shl 13)
        state = state xor (state shr 7)
        state = state xor (state shl 17)
        return state
    }

    /** Uniform Double in `[0.0, 1.0)` derived from the top 53 bits of [nextULong]. */
    fun nextUnitDouble(): Double = (nextULong() shr 11).toDouble() / (1UL shl 53).toDouble()

    fun nextDouble(
        min: Double,
        max: Double,
    ): Double = min + (max - min) * nextUnitDouble()

    fun nextFloat(
        min: Float,
        max: Float,
    ): Float = nextDouble(min.toDouble(), max.toDouble()).toFloat()
}

/**
 * Large feathered radial light source built strictly on a radial gradient (no blur)
 * so offscreen exports stay crisp across Android, iOS, and Desktop.
 */
@Composable
fun SoftGlow(
    color: Color,
    centerX: Float = 0.5f,
    centerY: Float = 0.5f,
    radius: Dp = 300.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val radiusPx = radius.toPx().coerceAtLeast(1f)
        val center = Offset(size.width * centerX, size.height * centerY)
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(color, color.copy(alpha = 0f)),
                center = center,
                radius = radiusPx,
            ),
        )
    }
}

object CardChrome {
    @Composable
    fun Logo(
        tint: Color,
        height: Dp = 21.dp,
        modifier: Modifier = Modifier,
    ) {
        OnvoWordmark(
            modifier = modifier.height(height),
            tint = tint,
        )
    }

    @Composable
    fun Footer(
        data: ShareCardData,
        tint: Color,
        modifier: Modifier = Modifier,
    ) {
        Text(
            text = data.footer,
            modifier = modifier,
            style = TextStyle(
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.SansSerif,
                color = tint,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Author's circular avatar (photo or brand-gradient initials fallback). */
@Composable
fun CardAvatar(
    data: ShareCardData,
    size: Dp = 96.dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape),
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
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                ShareCardBrand.GradientStart,
                                ShareCardBrand.GradientEnd,
                            ),
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = data.initial,
                    style = TextStyle(
                        fontSize = (size.value * 0.42f).sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.SansSerif,
                        color = Color.White,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

/** Real ONVO Guest avatar or neutral mask glyph when unavailable. */
@Composable
fun CardGuestAvatar(
    data: ShareCardData,
    size: Dp = 32.dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        val img = data.guestAvatar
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
                    .background(Color(0.85f, 0.85f, 0.85f)),
                contentAlignment = Alignment.Center,
            ) {
                GuestMaskGlyph(
                    size = size * 0.52f,
                    color = Color(0.50f, 0.50f, 0.50f),
                )
            }
        }
    }
}

/** Minimal crisp silhouette matching SF Symbol `theatermasks.fill` for anonymous guests. */
@Composable
private fun GuestMaskGlyph(
    size: Dp,
    color: Color,
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val mask = Path().apply {
            moveTo(w * 0.14f, h * 0.22f)
            cubicTo(w * 0.35f, h * 0.10f, w * 0.65f, h * 0.10f, w * 0.86f, h * 0.22f)
            lineTo(w * 0.86f, h * 0.55f)
            cubicTo(w * 0.86f, h * 0.80f, w * 0.66f, h * 0.92f, w * 0.50f, h * 0.94f)
            cubicTo(w * 0.34f, h * 0.92f, w * 0.14f, h * 0.80f, w * 0.14f, h * 0.55f)
            close()
        }
        drawPath(mask, color = color, style = Fill)
        val cutout = Color(0.85f, 0.85f, 0.85f)
        drawCircle(color = cutout, radius = w * 0.08f, center = Offset(w * 0.36f, h * 0.44f))
        drawCircle(color = cutout, radius = w * 0.08f, center = Offset(w * 0.64f, h * 0.44f))
        val smile = Path().apply {
            moveTo(w * 0.35f, h * 0.65f)
            quadraticTo(w * 0.50f, h * 0.78f, w * 0.65f, h * 0.65f)
            quadraticTo(w * 0.50f, h * 0.71f, w * 0.35f, h * 0.65f)
            close()
        }
        drawPath(smile, color = cutout, style = Fill)
    }
}

/** Typographic opening quote glyph matching SF Symbol `quote.opening` (Noir & Mono). */
@Composable
internal fun QuoteOpeningGlyph(
    size: Dp,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(width = size * 1.15f, height = size * 0.82f)) {
        val w = this.size.width
        val h = this.size.height
        for (idx in 0..1) {
            val ox = idx * w * 0.52f
            val r = w * 0.19f
            val cy = h * 0.62f
            val cx = ox + r + w * 0.04f
            drawCircle(color = color, radius = r, center = Offset(cx, cy))
            val tail = Path().apply {
                moveTo(cx - r * 0.92f, cy - r * 0.15f)
                cubicTo(
                    cx - r * 0.95f,
                    h * 0.16f,
                    cx - r * 0.15f,
                    h * 0.04f,
                    cx + r * 0.48f,
                    h * 0.06f,
                )
                lineTo(cx + r * 0.48f, h * 0.24f)
                cubicTo(
                    cx + r * 0.05f,
                    h * 0.24f,
                    cx - r * 0.22f,
                    h * 0.35f,
                    cx - r * 0.18f,
                    cy - r * 0.55f,
                )
                close()
            }
            drawPath(tail, color = color, style = Fill)
        }
    }
}

/** Display name + verified seal in a given size/color. */
@Composable
fun CardName(
    data: ShareCardData,
    sizeSp: Float = 20f,
    color: Color = Color.Black,
    sealColor: Color = ShareCardBrand.Brand,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = data.displayName,
            style = TextStyle(
                fontSize = sizeSp.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.SansSerif,
                color = color,
            ).autoDirection(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (data.verified) {
            CupertinoIcon(
                iconCode = CupertinoIcons.checkmarkSealFill,
                size = (sizeSp * 0.78f).dp,
                tint = sealColor,
            )
        }
    }
}

/** The "Ask me anything" capsule CTA on profile cards. */
@Composable
fun CardCTA(
    palette: CardPalette,
    modifier: Modifier = Modifier,
) {
    Text(
        text = tr("share.cardCta"),
        modifier = modifier
            .background(palette.accent, shape = CircleShape)
            .padding(horizontal = 22.dp, vertical = 11.dp),
        style = TextStyle(
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.SansSerif,
            color = palette.ctaText,
        ),
        maxLines = 1,
    )
}

/**
 * Q&A with real guest avatar → short connector stub → answer-author avatar.
 * Used by Container, Minimal, Frost, and CardEditorial (Aurora, Midnight, Ocean).
 */
@Composable
fun QAConnectorBlock(
    data: ShareCardData,
    palette: CardPalette,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start,
    ) {
        if (data.hasQuestion) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CardGuestAvatar(data = data, size = 32.dp)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = tr("guest.name"),
                        style = TextStyle(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.secondaryText,
                        ),
                        maxLines = 1,
                    )
                    Text(
                        text = data.question.orEmpty(),
                        style = TextStyle(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 20.sp,
                            color = palette.primaryText,
                        ).autoDirection(),
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            // Short connector stub between the two avatars (not a full-height rail).
            Box(
                modifier = Modifier
                    .padding(start = 15.dp, top = 4.dp, bottom = 4.dp)
                    .width(2.dp)
                    .height(14.dp)
                    .background(palette.connector),
            )
        }
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CardAvatar(data = data, size = 32.dp)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CardName(
                        data = data,
                        sizeSp = 15f,
                        color = palette.primaryText,
                        sealColor = palette.accent,
                    )
                    Text(
                        text = data.handle,
                        style = TextStyle(
                            fontSize = 13.sp,
                            color = palette.secondaryText,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val headline = data.headline
                if (!headline.isNullOrEmpty()) {
                    Text(
                        text = headline,
                        style = TextStyle(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 22.sp,
                            color = palette.primaryText,
                        ).autoDirection(),
                        maxLines = 8,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Centred profile identity block (ringed avatar, name, handle, bio, CTA). */
@Composable
fun ProfileIdentityBlock(
    data: ShareCardData,
    palette: CardPalette,
    avatarSize: Dp = 104.dp,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CardAvatar(
            data = data,
            size = avatarSize,
            modifier = Modifier.border(4.dp, palette.avatarRing, CircleShape),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            CardName(
                data = data,
                sizeSp = 22f,
                color = palette.primaryText,
                sealColor = palette.accent,
            )
            Text(
                text = data.handle,
                style = TextStyle(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.secondaryText,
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
                    color = palette.primaryText.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center,
                ).autoDirection(),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
        CardCTA(palette = palette, modifier = Modifier.padding(top = 2.dp))
    }
}

/**
 * Shared borderless editorial layout (logo top-left, Q&A/identity centred, footer bottom)
 * used by the gradient "scenery" templates: Aurora, Ocean, Midnight.
 */
@Composable
fun CardEditorial(
    data: ShareCardData,
    palette: CardPalette,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(vertical = 46.dp, horizontal = 32.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        CardChrome.Logo(tint = Color.White)
        Spacer(modifier = Modifier.weight(1f))
        if (data.kind == ShareCardKind.Post) {
            QAConnectorBlock(data = data, palette = palette)
        } else {
            ProfileIdentityBlock(data = data, palette = palette)
        }
        Spacer(modifier = Modifier.weight(1f))
        CardChrome.Footer(data = data, tint = Color.White.copy(alpha = 0.80f))
    }
}

/**
 * Centred "stage" layout for the portrait templates (Sunset, Spotlight): avatar →
 * name/handle → question + answer (posts) or bio + CTA (profiles).
 */
@Composable
fun CardPortrait(
    data: ShareCardData,
    palette: CardPalette,
    avatarRing: Color = Color.White.copy(alpha = 0.85f),
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val avatarSize = if (data.kind == ShareCardKind.Profile) 108.dp else 84.dp
        CardAvatar(
            data = data,
            size = avatarSize,
            modifier = Modifier
                .shadow(
                    elevation = 14.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.28f),
                    spotColor = Color.Black.copy(alpha = 0.28f),
                )
                .border(3.dp, avatarRing, CircleShape),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            CardName(
                data = data,
                sizeSp = if (data.kind == ShareCardKind.Profile) 23f else 18f,
                color = palette.primaryText,
                sealColor = palette.accent,
            )
            Text(
                text = data.handle,
                style = TextStyle(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.secondaryText,
                ),
                maxLines = 1,
            )
        }
        if (data.kind == ShareCardKind.Post) {
            Column(
                modifier = Modifier.padding(top = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (data.hasQuestion) {
                    Text(
                        text = data.question.orEmpty(),
                        style = TextStyle(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.secondaryText,
                            textAlign = TextAlign.Center,
                        ).autoDirection(),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = data.headline.orEmpty(),
                    style = TextStyle(
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.SansSerif,
                        lineHeight = 28.sp,
                        color = palette.primaryText,
                        textAlign = TextAlign.Center,
                    ).autoDirection(),
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            val headline = data.headline
            if (!headline.isNullOrEmpty()) {
                Text(
                    text = headline,
                    modifier = Modifier.padding(top = 2.dp),
                    style = TextStyle(
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        color = palette.primaryText.copy(alpha = 0.90f),
                        textAlign = TextAlign.Center,
                    ).autoDirection(),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            CardCTA(palette = palette, modifier = Modifier.padding(top = 2.dp))
        }
    }
}
