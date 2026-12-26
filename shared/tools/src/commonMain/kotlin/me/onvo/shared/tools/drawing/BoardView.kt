package me.onvo.shared.tools.drawing

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size

/** Which part of the drawing the screen shows, and how large. */
@Stable
internal class BoardView(
    private val width: Int,
    private val height: Int,
) {
    /** 1 shows the whole drawing. */
    var zoom by mutableStateOf(1f)
        private set
    private var pan by mutableStateOf(Offset.Zero)
    private var screen by mutableStateOf(Size.Zero)

    private val fitting: Float
        get() = if (screen.minDimension <= 0f) 1f else minOf(screen.width / width, screen.height / height)

    /** Pixels of the screen for one unit of the drawing. */
    val scale: Float get() = fitting * zoom

    /** The corner of the paper on the screen. */
    val origin: Offset
        get() = Offset((screen.width - width * scale) / 2, (screen.height - height * scale) / 2) + pan

    val isMoved: Boolean get() = zoom != 1f || pan != Offset.Zero

    fun resize(size: Size) {
        if (size == screen) return
        screen = size
        pan = limited(pan)
    }

    fun toDrawing(place: Offset): Offset = (place - origin) / scale

    /** Two fingers: what is between them stays between them. */
    fun transform(
        center: Offset,
        movement: Offset,
        factor: Float,
    ) {
        val held = toDrawing(center - movement)
        zoom = (zoom * factor).coerceIn(1f, MOST_ZOOM)
        val middle = Offset((screen.width - width * scale) / 2, (screen.height - height * scale) / 2)
        pan = limited(center - held * scale - middle)
    }

    fun zoomBy(factor: Float) = transform(Offset(screen.width / 2, screen.height / 2), Offset.Zero, factor)

    fun fit() {
        zoom = 1f
        pan = Offset.Zero
    }

    /** The paper never leaves the screen: one half of it always stays. */
    private fun limited(wanted: Offset): Offset {
        if (zoom == 1f) return Offset.Zero
        val x = width * scale / 2
        val y = height * scale / 2
        return Offset(wanted.x.coerceIn(-x, x), wanted.y.coerceIn(-y, y))
    }

    private companion object {
        const val MOST_ZOOM = 8f
    }
}
