package me.onvo.feature.projects.editors

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size

/**
 * Where the pictures of a game page stand in the editor: the cover over the whole width, and the
 * others below it in even columns. All numbers are pixels, from the left. Layout turns them for Arabic.
 */
internal data class ArtGrid(
    val width: Float,
    val columns: Int,
    val spacing: Float,
    /** The room between the cover and the others, with their title in it. */
    val title: Float,
    val aspect: Float = 16f / 9,
) {
    private val cover = Size(width, width / aspect)
    private val tile = ((width - spacing * (columns - 1)) / columns).let { Size(it, it / aspect) }

    fun place(index: Int): Rect {
        if (index == 0) return Rect(Offset.Zero, cover)
        val column = (index - 1) % columns
        val row = (index - 1) / columns
        return Rect(Offset(column * (tile.width + spacing), cover.height + title + row * (tile.height + spacing)), tile)
    }

    /** The height for this many places. */
    fun height(count: Int): Float = if (count == 0) 0f else place(count - 1).bottom

    /** The place under a point. The nearest one when the finger is between two or outside. */
    fun indexAt(
        point: Offset,
        count: Int,
    ): Int = (0 until count).minByOrNull { index ->
        val place = place(index)
        val x = point.x - point.x.coerceIn(place.left, place.right)
        val y = point.y - point.y.coerceIn(place.top, place.bottom)
        x * x + y * y
    } ?: 0
}
