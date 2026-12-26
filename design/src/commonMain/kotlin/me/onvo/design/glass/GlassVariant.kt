package me.onvo.design.glass

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * How a glass surface looks. Glass is for things that float over content: bars, floating buttons,
 * controls over art and in a game. Cards, rows and sheets are solid, and glass never sits on glass.
 */
@Immutable
sealed interface GlassVariant {
    /** Adapts to what is behind it and keeps the text colors of the theme readable. */
    data object Regular : GlassVariant

    /** More transparent and dark in both themes, for white icons over art, video or a game. */
    data object Clear : GlassVariant

    /** Colored glass that still shows its background. */
    data class Tinted(
        val color: Color,
    ) : GlassVariant

    /** The one floating primary action: lemon with ink on top. */
    data object Action : GlassVariant
}
