package me.onvo.design.media

import kotlin.math.max
import kotlin.math.min

/** The pixels a picture has to fill on screen. */
data class ImageTarget(
    val width: Int,
    val height: Int,
    val fills: Boolean = true,
) {
    /** Whether a picture of this size looks sharp here. Enlarging by a tenth is not visible. */
    fun isCovered(
        byWidth: Int,
        byHeight: Int,
    ): Boolean {
        if (byWidth <= 0 || byHeight <= 0) return true
        val horizontal = width.toDouble() / byWidth
        val vertical = height.toDouble() / byHeight
        return (if (fills) max(horizontal, vertical) else min(horizontal, vertical)) <= 1.1
    }

    companion object {
        /** For zooming in. Larger pictures are scaled down, so no upload can exhaust the memory. */
        const val DETAIL_PIXELS = 2560
        val Detail = ImageTarget(DETAIL_PIXELS, DETAIL_PIXELS, fills = false)
    }
}
