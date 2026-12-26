package me.onvo.feature.games.list

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp

/** Reaches both edges of the screen from inside a grid that has a [margin]. */
fun Modifier.bleed(margin: Dp): Modifier = layout { measurable, constraints ->
    val side = margin.roundToPx()
    val width = constraints.maxWidth + side * 2
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-side, 0) }
}
