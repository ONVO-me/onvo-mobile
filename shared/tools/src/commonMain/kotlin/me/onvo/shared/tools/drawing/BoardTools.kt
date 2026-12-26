package me.onvo.shared.tools.drawing

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/** What a finger on the paper does. */
internal sealed interface BoardMode {
    data class Ink(
        val tool: InkTool,
    ) : BoardMode

    data class Shape(
        val kind: ShapeKind,
    ) : BoardMode

    data object Fill : BoardMode

    /** Takes the color of a place, then goes back to the tool before. */
    data class Pick(
        val back: BoardMode,
    ) : BoardMode
}

/** The settings of the board: the tool, its color and its size. Every tool remembers its own size. */
@Stable
internal class BoardTools {
    var mode: BoardMode by mutableStateOf(BoardMode.Ink(InkTool.Pen))
        private set
    var color: Color by mutableStateOf(DrawingColors.first())
        private set
    var opacity by mutableStateOf(1f)
    var smoothing by mutableStateOf(0.45f)
    var tolerance by mutableStateOf(0.2f)

    /** Colors of the own choice, the newest first. */
    val ownColors = mutableStateListOf<Color>()
    private val sizes = mutableStateMapOf<BoardMode, Float>()

    /** Between 0 and 1. The pictures of the slider and the ink use [width]. */
    var size: Float
        get() = sizes[sizeKey] ?: DEFAULT_SIZES[sizeKey] ?: 0.2f
        set(value) {
            sizes[sizeKey] = value.coerceIn(0f, 1f)
        }

    /** In units of the drawing. Small sizes need finer steps, so the slider is not linear. */
    val width: Float get() = widthOf(size)

    private val sizeKey: BoardMode
        get() =
            when (val mode = mode) {
                is BoardMode.Pick -> mode.back
                is BoardMode.Shape -> BoardMode.Shape(ShapeKind.Line)
                else -> mode
            }

    fun choose(mode: BoardMode) {
        this.mode = mode
    }

    fun choose(color: Color) {
        this.color = color.copy(alpha = 1f)
        // Nobody picks a color for the eraser. They want to draw with it.
        if (mode == BoardMode.Ink(InkTool.Eraser)) mode = BoardMode.Ink(InkTool.Pen)
    }

    /** A color that is not in the row yet, from the color field or the picker. */
    fun chooseOwn(color: Color) {
        val solid = color.copy(alpha = 1f)
        choose(solid)
        if (DrawingColors.any { it.toArgb() == solid.toArgb() }) return
        ownColors.remove(solid)
        ownColors.add(0, solid)
        while (ownColors.size > MOST_OWN_COLORS) ownColors.removeAt(ownColors.lastIndex)
    }

    fun picked(color: Color) {
        chooseOwn(color)
        (mode as? BoardMode.Pick)?.let { mode = it.back }
    }

    private companion object {
        const val MOST_OWN_COLORS = 5
        val DEFAULT_SIZES =
            mapOf<BoardMode, Float>(
                BoardMode.Ink(InkTool.Pen) to 0.3f,
                BoardMode.Ink(InkTool.Marker) to 0.42f,
                BoardMode.Ink(InkTool.Highlighter) to 0.62f,
                BoardMode.Ink(InkTool.Eraser) to 0.6f,
                BoardMode.Shape(ShapeKind.Line) to 0.28f,
            )

        fun widthOf(size: Float) = 2f + 138f * size * size
    }
}

/** The ink in the row: black and white, then once around the circle. Lemon is ours. */
internal val DrawingColors =
    listOf(
        Color(0xFF111111),
        Color(0xFFFFFFFF),
        Color(0xFF8B8F87),
        Color(0xFFE5344B),
        Color(0xFFFF7A1A),
        Color(0xFFFFC83D),
        Color(0xFFC1FB55),
        Color(0xFF1FA45B),
        Color(0xFF21B8C7),
        Color(0xFF2F6BFF),
        Color(0xFF7B4DFF),
        Color(0xFFFF5CA8),
        Color(0xFF8A5A3B),
    )
