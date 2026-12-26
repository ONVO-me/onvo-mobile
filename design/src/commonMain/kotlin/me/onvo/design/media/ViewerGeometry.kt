package me.onvo.design.media

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.max
import kotlin.math.min

/** The largest rectangle with this shape in the middle of a space. */
internal fun fittedRect(
    space: Size,
    aspect: Float,
): Rect {
    if (space.width <= 0f || space.height <= 0f || aspect <= 0f) return Rect(Offset.Zero, space)
    val width = min(space.width, space.height * aspect)
    val height = width / aspect
    return Rect(Offset((space.width - width) / 2, (space.height - height) / 2), Size(width, height))
}

/**
 * How a picture that fills the screen is drawn while it grows out of a thumbnail or shrinks into it.
 *
 * @property visible the part of the screen-sized page that shows, before it is scaled and moved.
 * @property radius of the corners of [visible], before scaling.
 */
internal data class ThumbnailTransform(
    val scale: Float,
    val offset: Offset,
    val visible: Rect,
    val radius: Float,
) {
    companion object {
        /**
         * @param thumbnail where the thumbnail is on the screen. It shows the middle of the picture, cropped.
         * @param progress 0 is the thumbnail, 1 the open picture.
         * @param dragged where the finger has moved the open picture to.
         * @param draggedScale how much smaller the finger has made it.
         */
        fun at(
            progress: Float,
            screen: Size,
            aspect: Float,
            thumbnail: Rect,
            thumbnailRadius: Float,
            dragged: Offset = Offset.Zero,
            draggedScale: Float = 1f,
        ): ThumbnailTransform {
            val fitted = fittedRect(screen, aspect)
            if (fitted.width <= 0f || fitted.height <= 0f) return ThumbnailTransform(1f, Offset.Zero, Rect(Offset.Zero, screen), 0f)
            val small = max(thumbnail.width / fitted.width, thumbnail.height / fitted.height)
            val part = Size(thumbnail.width / small, thumbnail.height / small)
            val middle = Offset(screen.width / 2, screen.height / 2)
            val width = mix(part.width, fitted.width, progress)
            val height = mix(part.height, fitted.height, progress)
            return ThumbnailTransform(
                scale = mix(small, draggedScale, progress),
                offset =
                    Offset(
                        mix(thumbnail.center.x - middle.x, dragged.x, progress),
                        mix(thumbnail.center.y - middle.y, dragged.y, progress),
                    ),
                visible = Rect(Offset(middle.x - width / 2, middle.y - height / 2), Size(width, height)),
                radius = mix(thumbnailRadius / small, 0f, progress),
            )
        }

        private fun mix(
            from: Float,
            to: Float,
            progress: Float,
        ) = from + (to - from) * progress
    }
}

/** Zooming into one picture: numbers only. The picture lies in the middle of the space at zoom 1. */
internal data class Zoom(
    val scale: Float = 1f,
    val offset: Offset = Offset.Zero,
) {
    val isIn: Boolean get() = scale > 1.01f

    /** Keeps the point under the fingers in place while the scale changes. */
    fun changed(
        by: Float,
        around: Offset,
        pan: Offset,
        space: Size,
        limits: ClosedFloatingPointRange<Float>,
    ): Zoom {
        val next = (scale * by).coerceIn(limits)
        val focus = around - Offset(space.width / 2, space.height / 2)
        val moved = focus - (focus - offset) * (next / scale)
        return Zoom(next, moved + pan)
    }

    /** Moves the picture back until no edge is inside the space, unless it is smaller than the space. */
    fun settled(
        space: Size,
        picture: Size,
    ): Zoom {
        val scale = scale.coerceAtLeast(1f)
        val reach = reach(space, picture, scale)
        return Zoom(scale, Offset(offset.x.coerceIn(-reach.width, reach.width), offset.y.coerceIn(-reach.height, reach.height)))
    }

    /** Whether the picture can go on in the direction of a sideways drag. Otherwise the pager turns the page. */
    fun canPan(
        by: Offset,
        space: Size,
        picture: Size,
    ): Boolean {
        if (!isIn) return false
        val reach = reach(space, picture, scale)
        if (kotlin.math.abs(by.x) <= kotlin.math.abs(by.y)) return true
        return if (by.x > 0) offset.x < reach.width - 1 else offset.x > -reach.width + 1
    }

    companion object {
        fun reach(
            space: Size,
            picture: Size,
            scale: Float,
        ) = Size(max(0f, (picture.width * scale - space.width) / 2), max(0f, (picture.height * scale - space.height) / 2))

        /** The zoom at which the picture covers the whole space. */
        fun covering(
            space: Size,
            picture: Size,
        ): Float = if (picture.width <= 0f || picture.height <= 0f) 1f else max(space.width / picture.width, space.height / picture.height)
    }
}
