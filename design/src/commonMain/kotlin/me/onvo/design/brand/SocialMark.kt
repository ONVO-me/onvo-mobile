package me.onvo.design.brand

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.theme.OnvoTheme

/**
 * Logos and colors of other platforms, for profile links and share targets.
 * [code] is the name the API uses for the type of a profile link.
 */
enum class SocialBrand(
    val code: String,
    /** The color of a disc with a white logo on it. */
    val color: Color,
    private val path: String,
    /** Black, or too pale or dark for one of the themes: on the page it takes the text color. */
    private val isNeutral: Boolean = false,
) {
    Instagram("ig", Color(0xFFC2338C), SocialPaths.ig),
    X("tw", Color.Black, SocialPaths.tw, isNeutral = true),
    TikTok("tk", Color.Black, SocialPaths.tk, isNeutral = true),
    YouTube("yt", Color(0xFFE62121), SocialPaths.yt),
    Spotify("sp", Color(0xFF1CBA54), SocialPaths.sp),
    GitHub("gh", Color(0xFF24292F), SocialPaths.gh, isNeutral = true),
    LinkedIn("ln", Color(0xFF0D78B5), SocialPaths.ln),
    Facebook("fb", Color(0xFF1778F2), SocialPaths.fb),
    SoundCloud("sc", Color(0xFFFF5721), SocialPaths.sc),
    Pinterest("pt", Color(0xFFE61238), SocialPaths.pt),
    Snapchat("sn", Color(0xFFFAD600), SocialPaths.sn, isNeutral = true),
    Reddit("rd", Color(0xFFFF4500), SocialPaths.rd),
    WhatsApp("wa", Color(0xFF26D473), SocialPaths.wa),
    Behance("bh", Color(0xFF0054FF), SocialPaths.bh),
    Anghami("an", Color(0xFF8C33D9), SocialPaths.an),
    Mail("gm", Color(0xFF808080), SocialPaths.gm, isNeutral = true),

    /** A share target only; profiles have no Telegram link. */
    Telegram("tg", Color(0xFF229ED9), SocialPaths.tg),
    ;

    val vector: ImageVector by lazy { BrandVectors.glyph(name, path) }

    /** The color of the logo when it stands on the page itself. */
    val glyphColor: Color
        @Composable get() = if (isNeutral) OnvoTheme.colors.text else color

    /** The color of the logo on a disc of [color]. */
    val onColor: Color get() = if (this == Snapchat) Color.Black else Color.White

    companion object {
        fun of(code: String): SocialBrand? = entries.find { it.code == code }
    }
}

/**
 * The logo of a platform, in the current color or, with [onDisc], white on a disc of its own color.
 * It is silent for TalkBack: the name belongs beside it or on the button around it.
 */
@Composable
fun SocialMark(
    brand: SocialBrand,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    onDisc: Boolean = false,
    tint: Color = LocalContentColor.current,
) {
    if (onDisc) {
        Box(
            modifier.size(size).background(brand.color, CircleShape).border(0.5.dp, OnvoTheme.colors.artEdge, CircleShape),
            Alignment.Center,
        ) { Logo(brand.vector, size / 2, brand.onColor) }
    } else {
        Logo(brand.vector, size, tint, modifier)
    }
}

/** The same by the code of a profile link, such as "ig". Unknown codes draw nothing. */
@Composable
fun SocialMark(
    code: String,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    onDisc: Boolean = false,
    tint: Color = LocalContentColor.current,
) {
    SocialBrand.of(code)?.let { SocialMark(it, modifier, size, onDisc, tint) }
}

@Composable
private fun Logo(
    vector: ImageVector,
    size: Dp,
    tint: Color,
    modifier: Modifier = Modifier,
) = Image(rememberVectorPainter(vector), null, modifier.size(size), colorFilter = ColorFilter.tint(tint))
