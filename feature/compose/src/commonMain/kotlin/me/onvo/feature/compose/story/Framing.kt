package me.onvo.feature.compose.story

import kotlin.math.max
import kotlin.math.min

/**
 * Cuts a photo to the shape of a frame. All numbers are shares, so the same part means the same
 * picture on the screen and in the file.
 *
 * @param photo width through height of the photo.
 * @param frame width through height of the frame.
 */
class Framing(
    private val photo: Float,
    private val frame: Float,
) {
    /** The largest part with the shape of the frame, from the middle. */
    val middle: PhotoPart
        get() {
            val width = min(1f, frame / photo)
            val height = min(1f, photo / frame)
            return PhotoPart((1 - width) / 2, (1 - height) / 2, width, height)
        }

    /** The finger moved by this share of the frame, and the photo follows it. */
    fun panned(
        part: PhotoPart,
        dx: Float,
        dy: Float,
    ): PhotoPart = held(part.copy(left = part.left - dx * part.width, top = part.top - dy * part.height))

    /** Enlarges around a point of the frame, which stays under the fingers. */
    fun zoomed(
        part: PhotoPart,
        by: Float,
        atX: Float = 0.5f,
        atY: Float = 0.5f,
    ): PhotoPart {
        val all = middle
        val width = (part.width / by).coerceIn(all.width / CLOSEST, all.width)
        val height = width / all.width * all.height
        return held(
            PhotoPart(
                left = part.left + (part.width - width) * atX,
                top = part.top + (part.height - height) * atY,
                width = width,
                height = height,
            ),
        )
    }

    /** No empty edge can come into the frame. */
    private fun held(part: PhotoPart): PhotoPart = part.copy(
        left = part.left.coerceIn(0f, max(0f, 1 - part.width)),
        top = part.top.coerceIn(0f, max(0f, 1 - part.height)),
    )

    private companion object {
        const val CLOSEST = 5f
    }
}
