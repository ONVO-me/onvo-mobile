package me.onvo.ui.feature.share

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import me.onvo.ui.feature.share.cards.AuroraCard
import me.onvo.ui.feature.share.cards.BubbleCard
import me.onvo.ui.feature.share.cards.ContainerCard
import me.onvo.ui.feature.share.cards.FrostCard
import me.onvo.ui.feature.share.cards.MidnightCard
import me.onvo.ui.feature.share.cards.MinimalCard
import me.onvo.ui.feature.share.cards.MonoCard
import me.onvo.ui.feature.share.cards.NoirCard
import me.onvo.ui.feature.share.cards.OceanCard
import me.onvo.ui.feature.share.cards.RetroCard
import me.onvo.ui.feature.share.cards.SpotlightCard
import me.onvo.ui.feature.share.cards.SunsetCard

/**
 * The 12 available share-card templates, in exact iOS picker order.
 *
 * Free cards sit at the front (`Noir`, `Mono`, `Container`) and the tail
 * (`Midnight`, `Spotlight`, `Ocean`); the 6 onvo Plus looks sit in between so
 * the picker opens on a usable free style.
 */
enum class ShareCardTemplate(
    val rawValue: String,
) {
    Noir("noir"),
    Mono("mono"),
    Container("container"),
    Aurora("aurora"),
    Sunset("sunset"),
    Minimal("minimal"),
    Frost("frost"),
    Retro("retro"),
    Bubble("bubble"),
    Midnight("midnight"),
    Spotlight("spotlight"),
    Ocean("ocean"),
    ;

    /** i18n key (`share.template.<rawValue>`) resolved via `tr(titleKey)`. */
    val titleKey: String
        get() = "share.template.$rawValue"

    /** Everything outside [free] requires onvo Plus at share/export time. */
    val isPremium: Boolean
        get() = this !in free

    companion object {
        /** Templates anyone can share without onvo Plus. */
        val free: Set<ShareCardTemplate> =
            setOf(
                Noir,
                Mono,
                Container,
                Midnight,
                Spotlight,
                Ocean,
            )

        /** Default look the share sheet opens on — the first free template. */
        val initial: ShareCardTemplate = Noir
    }
}

/** Fixed 9:16 logical canvas — rendered at 3× (`Density(3f)`) for a 1080×1920 PNG export. */
val ShareCardCanvasSize: DpSize = DpSize(width = 360.dp, height = 640.dp)

const val SHARE_CARD_EXPORT_SCALE: Float = 3f
const val SHARE_CARD_EXPORT_WIDTH_PX: Int = 1080
const val SHARE_CARD_EXPORT_HEIGHT_PX: Int = 1920

/**
 * Renders the chosen [template] at the fixed 360×640 dp (9:16) card canvas with
 * `fontScale = 1f` so poster typography stays identical to iOS exports regardless of
 * system accessibility text scaling.
 */
@Composable
fun ShareCardView(
    template: ShareCardTemplate,
    data: ShareCardData,
    modifier: Modifier = Modifier,
) {
    val baseDensity = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density = baseDensity.density, fontScale = 1f),
    ) {
        Box(
            modifier = modifier
                .requiredSize(ShareCardCanvasSize)
                .clipToBounds(),
        ) {
            when (template) {
                ShareCardTemplate.Noir -> NoirCard(data)
                ShareCardTemplate.Mono -> MonoCard(data)
                ShareCardTemplate.Container -> ContainerCard(data)
                ShareCardTemplate.Aurora -> AuroraCard(data)
                ShareCardTemplate.Sunset -> SunsetCard(data)
                ShareCardTemplate.Minimal -> MinimalCard(data)
                ShareCardTemplate.Frost -> FrostCard(data)
                ShareCardTemplate.Retro -> RetroCard(data)
                ShareCardTemplate.Bubble -> BubbleCard(data)
                ShareCardTemplate.Midnight -> MidnightCard(data)
                ShareCardTemplate.Spotlight -> SpotlightCard(data)
                ShareCardTemplate.Ocean -> OceanCard(data)
            }
        }
    }
}
