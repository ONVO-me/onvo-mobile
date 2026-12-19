package me.onvo.ui.feature.profile

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import me.onvo.domain.feature.profile.SocialLink
import me.onvo.domain.feature.profile.SocialLinkKind
import me.onvo.ui.common.SocialBrand
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoSpacing
import org.jetbrains.compose.resources.DrawableResource

/**
 * Legacy icon bundle kept as a compatibility shim while `composeApp/App.kt` and
 * `SettingsSubRoots.kt` migrate to design-system's [SocialBrand].
 */
@Deprecated("Use me.onvo.ui.common.SocialBrand directly")
data class SocialIcons(
    val twitter: DrawableResource,
    val instagram: DrawableResource,
    val tiktok: DrawableResource,
    val youtube: DrawableResource,
    val snapchat: DrawableResource,
    val facebook: DrawableResource,
    val linkedIn: DrawableResource,
    val github: DrawableResource,
    val reddit: DrawableResource,
    val pinterest: DrawableResource,
    val spotify: DrawableResource,
    val soundcloud: DrawableResource,
    val whatsapp: DrawableResource,
    val gmail: DrawableResource,
    val anghami: DrawableResource,
    val behance: DrawableResource,
)

@Deprecated("Use me.onvo.ui.common.SocialBrand directly")
@Suppress("DEPRECATION")
val LocalSocialIcons = staticCompositionLocalOf<SocialIcons?> { null }

@Suppress("DEPRECATION")
internal fun SocialIcons?.resolve(kind: SocialLinkKind): DrawableResource? =
    when (kind) {
        SocialLinkKind.Twitter -> this?.twitter
        SocialLinkKind.Instagram -> this?.instagram
        SocialLinkKind.TikTok -> this?.tiktok
        SocialLinkKind.YouTube -> this?.youtube
        SocialLinkKind.Snapchat -> this?.snapchat
        SocialLinkKind.Facebook -> this?.facebook
        SocialLinkKind.LinkedIn -> this?.linkedIn
        SocialLinkKind.GitHub -> this?.github
        SocialLinkKind.Reddit -> this?.reddit
        SocialLinkKind.Pinterest -> this?.pinterest
        SocialLinkKind.Spotify -> this?.spotify
        SocialLinkKind.SoundCloud -> this?.soundcloud
        SocialLinkKind.WhatsApp -> this?.whatsapp
        SocialLinkKind.Email -> this?.gmail
        SocialLinkKind.Anghami -> this?.anghami
        SocialLinkKind.Behance -> this?.behance
        SocialLinkKind.Discord,
        SocialLinkKind.Website,
        -> null
    }

/**
 * Best-effort tappable URL matching iOS `ProfileLink.resolvedURL`.
 * Prepends `https://` (or `mailto:` for email links) when the stored value omits a scheme.
 */
internal fun resolveSocialLinkUrl(link: SocialLink): String? {
    val raw = link.handle.trim()
    if (raw.isEmpty()) return null
    if (raw.contains("://") || raw.startsWith("mailto:", ignoreCase = true)) return raw
    return if (link.kind == SocialLinkKind.Email) "mailto:$raw" else "https://$raw"
}

/**
 * Adaptive wrapping grid of social link glyphs matching iOS `ProfileView.socialLinks`:
 * 26dp cells spaced by [OnvoSpacing.md] (12dp), containing 24dp uniform-tint template glyphs
 * sourced from [SocialBrand]. Wraps onto additional rows cleanly inside a `LazyColumn`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SocialLinksGrid(
    links: ImmutableList<SocialLink>,
    onClick: (url: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val resolved = links.mapNotNull { link -> resolveSocialLinkUrl(link)?.let { url -> link to url } }
    if (resolved.isEmpty()) return

    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        resolved.forEach { (link, url) ->
            Box(
                modifier =
                    Modifier
                        .size(26.dp)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = link.kind.name,
                            onClick = { onClick(url) },
                        ),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = SocialBrand.painter(link.kind),
                    contentDescription = link.kind.name,
                    contentScale = ContentScale.Fit,
                    colorFilter = ColorFilter.tint(OnvoColor.primary),
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

@Deprecated("Use SocialLinksGrid instead")
@Composable
fun SocialLinksRow(
    links: ImmutableList<SocialLink>,
    onClick: (SocialLink) -> Unit,
    modifier: Modifier = Modifier,
) {
    SocialLinksGrid(
        links = links,
        onClick = { url ->
            val match = links.firstOrNull { resolveSocialLinkUrl(it) == url }
            if (match != null) onClick(match)
        },
        modifier = modifier,
    )
}
