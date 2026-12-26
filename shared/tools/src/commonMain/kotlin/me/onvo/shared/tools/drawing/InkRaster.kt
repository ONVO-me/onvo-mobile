package me.onvo.shared.tools.drawing

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

/**
 * The finished steps as pixels, without the paper. Drawing hundreds of paths again for every frame
 * would be slow. Now and then it keeps a copy, so that undo repeats a few steps and not all of them.
 */
internal class InkRaster(
    private val width: Int,
    private val height: Int,
) {
    val image = ImageBitmap(width, height)
    private val canvas = Canvas(image)
    private val scope = CanvasDrawScope()
    private var drawn: List<DrawingStep> = emptyList()
    private val copies = ArrayDeque<Copy>()

    private class Copy(
        val count: Int,
        val image: ImageBitmap,
    )

    /** Makes the picture show exactly [steps]. */
    fun show(steps: List<DrawingStep>) {
        val same = commonStart(drawn, steps)
        if (same < drawn.size) restore(same)
        for (i in drawn.size until steps.size) {
            apply(steps[i])
            val count = i + 1
            // Pouring is by far the slowest step, so it is worth a copy at once.
            if (count % COPY_EVERY == 0 || steps[i] is DrawingStep.Fill) keepCopy(count)
        }
        drawn = steps
    }

    /** The color of one place, or null where there is only paper. */
    fun colorAt(
        x: Int,
        y: Int,
    ): Color? {
        if (x !in 0 until width || y !in 0 until height) return null
        val pixel = IntArray(1)
        image.readPixels(pixel, x, y, 1, 1)
        return Color(pixel[0]).takeIf { it.alpha > 0f }
    }

    /** Leaves [drawn] with the steps that the picture shows afterwards. */
    private fun restore(count: Int) {
        while (copies.isNotEmpty() && copies.last().count > count) copies.removeLast()
        val copy = copies.lastOrNull()
        draw {
            drawRect(Color.Transparent, blendMode = BlendMode.Clear)
            copy?.let { drawImage(it.image, blendMode = BlendMode.Src) }
        }
        drawn = drawn.subList(0, copy?.count ?: 0).toList()
    }

    private fun apply(step: DrawingStep) {
        when (step) {
            is DrawingStep.Ink, is DrawingStep.Shape -> draw { drawStep(step) }
            is DrawingStep.Fill -> fill(step)
            DrawingStep.Clear -> draw { drawRect(Color.Transparent, blendMode = BlendMode.Clear) }
            is DrawingStep.Paper -> Unit
        }
    }

    private fun fill(step: DrawingStep.Fill) {
        val pixels = IntArray(width * height)
        image.readPixels(pixels)
        val mask = FloodFill.mask(pixels, width, height, step.x.toInt(), step.y.toInt(), step.tolerance) ?: return
        val color = Color(step.color).copy(alpha = step.opacity).toArgb()
        val poured = IntArray(pixels.size) { if (mask[it]) color else 0 }
        // Below the ink: the pour reaches under the soft edges of the lines around it.
        val isOnPaper = pixels[step.y.toInt() * width + step.x.toInt()] ushr 24 == 0
        draw {
            drawImage(
                imageOf(poured, width, height),
                blendMode = if (isOnPaper) BlendMode.DstOver else BlendMode.SrcOver,
            )
        }
    }

    private fun keepCopy(count: Int) {
        val copy = ImageBitmap(width, height)
        scope.draw(Density(1f), LayoutDirection.Ltr, Canvas(copy), size) { drawImage(image) }
        copies.addLast(Copy(count, copy))
        if (copies.size > MOST_COPIES) copies.removeFirst()
    }

    private fun draw(block: DrawScope.() -> Unit) = scope.draw(Density(1f), LayoutDirection.Ltr, canvas, size, block)

    private val size get() = Size(width.toFloat(), height.toFloat())

    private fun commonStart(
        a: List<DrawingStep>,
        b: List<DrawingStep>,
    ): Int {
        val shorter = minOf(a.size, b.size)
        // Steps never change, so the same place holds either the same object or another step.
        for (i in 0 until shorter) if (a[i] !== b[i]) return i
        return shorter
    }

    private companion object {
        const val COPY_EVERY = 10
        const val MOST_COPIES = 3
    }
}

/** A picture from ARGB numbers, row after row. */
internal expect fun imageOf(
    pixels: IntArray,
    width: Int,
    height: Int,
): ImageBitmap
