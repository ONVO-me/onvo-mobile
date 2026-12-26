package me.onvo.feature.games.state

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import kotlin.math.floor
import kotlin.math.max

/** Measures of a page of games, from its width. */
@Immutable
data class StoreLayout(
    val width: Dp,
    val hasLargeText: Boolean = false,
) {
    /** Tablets and landscape phones. */
    val isWide: Boolean = width >= 600.dp

    val margin: Dp = floor(((width - MAX_CONTENT) / 2).value).dp.coerceAtLeast(16.dp)

    val content: Dp = (width - margin * 2).coerceAtLeast(0.dp)

    val columns: Int =
        if (hasLargeText) {
            if (isWide) 2 else 1
        } else {
            max(((content + Gutter) / ((if (isWide) 210.dp else 160.dp) + Gutter)).toInt(), 2)
        }

    /** One card of the grid. */
    val cell: Dp = ((content - Gutter * (columns - 1)) / columns).coerceAtLeast(0.dp)

    /** The next poster always shows its edge, which says that there is more. */
    val hero: Dp = (content - 16.dp).coerceIn(0.dp, 640.dp)

    /** One page of the ranking. */
    val rankedPage: Dp = (content - 28.dp).coerceIn(0.dp, 400.dp)

    /** One card in a row that scrolls sideways. */
    val railCard: Dp = if (isWide) 260.dp else (content * 0.62f).coerceIn(0.dp, 240.dp)

    /** One open room. */
    val roomCard: Dp = if (hasLargeText) (content - 16.dp).coerceIn(0.dp, 320.dp) else (content - 48.dp).coerceIn(0.dp, 280.dp)

    companion object {
        val Gutter = 12.dp
        private val MAX_CONTENT = 1080.dp
    }
}
