package me.onvo.ui.common

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Language
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import me.onvo.domain.feature.profile.SocialLinkKind
import me.onvo.ui.resources.Res
import me.onvo.ui.resources.social_an
import me.onvo.ui.resources.social_bh
import me.onvo.ui.resources.social_fb
import me.onvo.ui.resources.social_gh
import me.onvo.ui.resources.social_gm
import me.onvo.ui.resources.social_ig
import me.onvo.ui.resources.social_ln
import me.onvo.ui.resources.social_pt
import me.onvo.ui.resources.social_rd
import me.onvo.ui.resources.social_sc
import me.onvo.ui.resources.social_sn
import me.onvo.ui.resources.social_sp
import me.onvo.ui.resources.social_tk
import me.onvo.ui.resources.social_tw
import me.onvo.ui.resources.social_wa
import me.onvo.ui.resources.social_yt
import me.onvo.ui.theme.OnvoColor
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/**
 * Brand colors and template-tinted glyph assets for all 16 iOS social providers
 * (mirroring iOS `SocialBrand.swift`), plus safe vector fallbacks for `Website`/`Discord`.
 */
object SocialBrand {
    /** Returns the bundled 128x128 template PNG resource for the 16 social brands, or null for generic kinds. */
    fun drawableResource(kind: SocialLinkKind): DrawableResource? =
        when (kind) {
            SocialLinkKind.Instagram -> Res.drawable.social_ig
            SocialLinkKind.Twitter -> Res.drawable.social_tw
            SocialLinkKind.TikTok -> Res.drawable.social_tk
            SocialLinkKind.YouTube -> Res.drawable.social_yt
            SocialLinkKind.Spotify -> Res.drawable.social_sp
            SocialLinkKind.GitHub -> Res.drawable.social_gh
            SocialLinkKind.LinkedIn -> Res.drawable.social_ln
            SocialLinkKind.Facebook -> Res.drawable.social_fb
            SocialLinkKind.SoundCloud -> Res.drawable.social_sc
            SocialLinkKind.Pinterest -> Res.drawable.social_pt
            SocialLinkKind.Snapchat -> Res.drawable.social_sn
            SocialLinkKind.Reddit -> Res.drawable.social_rd
            SocialLinkKind.WhatsApp -> Res.drawable.social_wa
            SocialLinkKind.Behance -> Res.drawable.social_bh
            SocialLinkKind.Anghami -> Res.drawable.social_an
            SocialLinkKind.Email -> Res.drawable.social_gm
            SocialLinkKind.Discord,
            SocialLinkKind.Website -> null
        }

    @Composable
    fun painter(kind: SocialLinkKind): Painter {
        val drawable = drawableResource(kind)
        if (drawable != null) return painterResource(drawable)
        return when (kind) {
            SocialLinkKind.Discord -> rememberVectorPainter(Icons.Rounded.Forum)
            else -> rememberVectorPainter(Icons.Rounded.Language)
        }
    }

    /** Exact RGB brand colors ported from iOS `SocialBrand.color(_:)`. */
    fun color(kind: SocialLinkKind): Color =
        when (kind) {
            SocialLinkKind.Instagram -> Color(0xFFC2338C)
            SocialLinkKind.Twitter -> Color.Black
            SocialLinkKind.TikTok -> Color.Black
            SocialLinkKind.YouTube -> Color(0xFFE62121)
            SocialLinkKind.Spotify -> Color(0xFF1CBA54)
            SocialLinkKind.GitHub -> Color(0xFF555555)
            SocialLinkKind.LinkedIn -> Color(0xFF0D78B5)
            SocialLinkKind.Facebook -> Color(0xFF1778F2)
            SocialLinkKind.SoundCloud -> Color(0xFFFF5721)
            SocialLinkKind.Pinterest -> Color(0xFFE61238)
            SocialLinkKind.Snapchat -> Color(0xFFFAF600)
            SocialLinkKind.Reddit -> Color(0xFFFF4500)
            SocialLinkKind.WhatsApp -> Color(0xFF26D473)
            SocialLinkKind.Behance -> Color(0xFF0054FF)
            SocialLinkKind.Anghami -> Color(0xFF8C33D9)
            SocialLinkKind.Email -> Color(0xFF8E8E93)
            SocialLinkKind.Discord -> Color(0xFF5865F2)
            SocialLinkKind.Website -> Color(0xFF6D3DF5)
        }

    /**
     * Theme-aware glyph tint matching iOS `SocialBrand.glyphColor(_:)`:
     * X/TikTok invert to [OnvoColor.primary], GitHub uses `primary @ 0.55`.
     */
    @Composable
    fun glyphColor(kind: SocialLinkKind): Color =
        when (kind) {
            SocialLinkKind.Twitter,
            SocialLinkKind.TikTok -> OnvoColor.primary
            SocialLinkKind.GitHub -> OnvoColor.primary.copy(alpha = 0.55f)
            else -> color(kind)
        }
}
