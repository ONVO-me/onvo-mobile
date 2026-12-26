package me.onvo.shared.tools.drawing

import kotlin.math.abs

internal object FloodFill {
    /**
     * The area around a place that has about the same color, as a mask with one entry per pixel.
     * It grows by one pixel, because the soft edge of a line would leave a bright gap.
     * Null when the place is outside.
     *
     * @param pixels ARGB numbers, row after row.
     */
    fun mask(
        pixels: IntArray,
        width: Int,
        height: Int,
        x: Int,
        y: Int,
        tolerance: Float,
    ): BooleanArray? {
        if (x !in 0 until width || y !in 0 until height) return null
        val target = pixels[y * width + x]
        val limit = (tolerance.coerceIn(0f, 1f) * 255).toInt()
        val mask = BooleanArray(pixels.size)
        var stack = IntArray(1024)
        var depth = 0

        fun push(index: Int) {
            if (depth == stack.size) stack = stack.copyOf(depth * 2)
            stack[depth++] = index
        }

        fun fits(index: Int) = !mask[index] && isNear(pixels[index], target, limit)
        push(y * width + x)
        while (depth > 0) {
            val index = stack[--depth]
            if (!fits(index)) continue
            val row = index / width * width
            var left = index
            while (left > row && fits(left - 1)) left--
            var right = index
            while (right < row + width - 1 && fits(right + 1)) right++
            for (i in left..right) mask[i] = true
            for (neighbour in intArrayOf(-width, width)) {
                var isInside = false
                for (i in left..right) {
                    val next = i + neighbour
                    val isOpen = next in pixels.indices && fits(next)
                    // One entry per run of open pixels is enough: the run finds its own ends.
                    if (isOpen && !isInside) push(next)
                    isInside = isOpen
                }
            }
        }
        return grown(mask, width)
    }

    private fun isNear(
        a: Int,
        b: Int,
        limit: Int,
    ): Boolean {
        if (a == b) return true
        val alphaA = a ushr 24
        val alphaB = b ushr 24
        // Empty pixels have no color that could be compared.
        if (alphaA == 0 && alphaB == 0) return true
        if (abs(alphaA - alphaB) > limit) return false
        return abs((a shr 16 and 0xFF) - (b shr 16 and 0xFF)) <= limit &&
            abs((a shr 8 and 0xFF) - (b shr 8 and 0xFF)) <= limit &&
            abs((a and 0xFF) - (b and 0xFF)) <= limit
    }

    private fun grown(
        mask: BooleanArray,
        width: Int,
    ): BooleanArray {
        val result = mask.copyOf()
        for (i in mask.indices) {
            if (!mask[i]) continue
            val column = i % width
            if (column > 0) result[i - 1] = true
            if (column < width - 1) result[i + 1] = true
            if (i >= width) result[i - width] = true
            if (i + width < mask.size) result[i + width] = true
        }
        return result
    }
}
