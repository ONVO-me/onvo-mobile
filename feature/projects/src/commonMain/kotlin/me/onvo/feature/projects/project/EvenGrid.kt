package me.onvo.feature.projects.project

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import me.onvo.design.theme.OnvoSpacing

/** A small grid inside a page that scrolls by itself. The tiles of one row have one height. */
@Composable
internal fun EvenGrid(
    /** As many columns as fit with this width. */
    tile: Dp,
    modifier: Modifier = Modifier,
    spacing: Dp = OnvoSpacing.sm,
    content: @Composable () -> Unit,
) = Layout(content, modifier) { tiles, constraints ->
    val gap = spacing.roundToPx()
    val columns = ((constraints.maxWidth + gap) / (tile.roundToPx() + gap)).coerceIn(1, tiles.size.coerceAtLeast(1))
    val width = (constraints.maxWidth - gap * (columns - 1)) / columns
    val rows =
        tiles.chunked(columns).map { row ->
            val height = row.maxOf { it.minIntrinsicHeight(width) }
            row.map { it.measure(Constraints(width, width, height, Constraints.Infinity)) }
        }
    val height = rows.sumOf { row -> row.maxOf { it.height } } + gap * (rows.size - 1).coerceAtLeast(0)
    layout(constraints.maxWidth, height) {
        var top = 0
        for (row in rows) {
            row.forEachIndexed { index, place -> place.placeRelative(index * (width + gap), top) }
            top += row.maxOf { it.height } + gap
        }
    }
}
