package me.onvo.design.media

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.max
import kotlin.math.min

/** Where a picture lies on the crop screen: its top left corner, and screen pixels per picture pixel. */
internal data class CropPlace(
    val origin: Offset,
    val zoom: Float,
)

/** The numbers behind the crop screen. */
internal object CropGeometry {
    const val MOST_ZOOM = 5f

    /** The largest frame of this shape inside the [room] left by the bars. */
    fun frame(
        room: Rect,
        aspect: Float,
    ): Rect {
        val fitted = fittedRect(room.size, aspect)
        return fitted.translate(room.topLeft)
    }

    /** The smallest zoom at which a picture still covers the frame. */
    fun coveringZoom(
        frame: Rect,
        picture: Size,
    ): Float = if (picture.width <= 0f || picture.height <= 0f) 1f else max(frame.width / picture.width, frame.height / picture.height)

    /** The middle of the picture in the middle of the frame, as small as the frame allows. */
    fun centered(
        frame: Rect,
        picture: Size,
        zoom: Float = coveringZoom(frame, picture),
    ): CropPlace = CropPlace(frame.center - Offset(picture.width * zoom / 2, picture.height * zoom / 2), zoom)

    /** Moves and zooms with the fingers. The frame stays covered. */
    fun moved(
        place: CropPlace,
        frame: Rect,
        picture: Size,
        around: Offset,
        pan: Offset,
        by: Float,
    ): CropPlace {
        val smallest = coveringZoom(frame, picture)
        val zoom = (place.zoom * by).coerceIn(smallest, smallest * MOST_ZOOM)
        val origin = around - (around - place.origin) * (zoom / place.zoom) + pan
        return covering(CropPlace(origin, zoom), frame, picture)
    }

    /** The nearest place that leaves no empty edge in the frame. */
    fun covering(
        place: CropPlace,
        frame: Rect,
        picture: Size,
    ): CropPlace {
        val zoom = max(place.zoom, coveringZoom(frame, picture))
        val width = picture.width * zoom
        val height = picture.height * zoom
        // Rounding can make the picture a hair smaller than the frame.
        val x = place.origin.x.coerceIn(min(frame.right - width, frame.left), frame.left)
        val y = place.origin.y.coerceIn(min(frame.bottom - height, frame.top), frame.top)
        return CropPlace(Offset(x, y), zoom)
    }

    /** What is inside the frame, in shares of the picture from 0 to 1. */
    fun keptPart(
        place: CropPlace,
        frame: Rect,
        picture: Size,
    ): Rect {
        val width = picture.width * place.zoom
        val height = picture.height * place.zoom
        if (width <= 0f || height <= 0f) return Rect(0f, 0f, 1f, 1f)
        return Rect(
            ((frame.left - place.origin.x) / width).coerceIn(0f, 1f),
            ((frame.top - place.origin.y) / height).coerceIn(0f, 1f),
            ((frame.right - place.origin.x) / width).coerceIn(0f, 1f),
            ((frame.bottom - place.origin.y) / height).coerceIn(0f, 1f),
        )
    }

    /**
     * A free frame after one of its edges or corners was dragged.
     *
     * @param handle which edges move: -1 is left or top, 1 is right or bottom, 0 is none.
     * @param limits the picture on the screen, as far as the bars leave it free.
     */
    fun resized(
        frame: Rect,
        handle: Offset,
        by: Offset,
        limits: Rect,
        smallest: Float,
    ): Rect {
        var (left, top, right, bottom) = frame
        val least = min(smallest, min(limits.width, limits.height))
        if (handle.x < 0) left = (left + by.x).coerceIn(limits.left, max(limits.left, right - least))
        if (handle.x > 0) right = (right + by.x).coerceIn(min(limits.right, left + least), limits.right)
        if (handle.y < 0) top = (top + by.y).coerceIn(limits.top, max(limits.top, bottom - least))
        if (handle.y > 0) bottom = (bottom + by.y).coerceIn(min(limits.bottom, top + least), limits.bottom)
        return Rect(left, top, right, bottom)
    }

    /** Which edges a finger takes. Null in the middle of the frame, where it moves the picture. */
    fun handle(
        frame: Rect,
        at: Offset,
        reach: Float,
    ): Offset? {
        val isNear = at.x in frame.left - reach..frame.right + reach && at.y in frame.top - reach..frame.bottom + reach
        if (!isNear) return null

        fun side(
            value: Float,
            low: Float,
            high: Float,
        ) = when {
            value < low + reach && value - low <= high - value -> -1f
            value > high - reach -> 1f
            else -> 0f
        }
        return Offset(side(at.x, frame.left, frame.right), side(at.y, frame.top, frame.bottom)).takeIf { it != Offset.Zero }
    }
}
