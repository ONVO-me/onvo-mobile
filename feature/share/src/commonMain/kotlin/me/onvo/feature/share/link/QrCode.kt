package me.onvo.feature.share.link

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import io.github.alexzhirkevich.qrose.QrCodePainter
import io.github.alexzhirkevich.qrose.options.QrCodeMatrix
import io.github.alexzhirkevich.qrose.options.QrCodeShape
import io.github.alexzhirkevich.qrose.options.QrErrorCorrectionLevel
import io.github.alexzhirkevich.qrose.options.QrOptions
import io.github.alexzhirkevich.qrose.options.QrShapes
import kotlin.math.floor
import me.onvo.design.theme.OnvoColors

/**
 * The code of an address with the ONVO mark in the middle. Always dark on white, because many
 * cameras do not read the opposite.
 */
internal class QrCode(
    address: String,
) {
    /** Level H repairs almost a third of the code. The mark covers four percent. */
    private val modules = modulesOf(address, QrErrorCorrectionLevel.High)

    /** Modules on one side, without the quiet zone. */
    val size: Int get() = modules.size

    fun isDark(
        column: Int,
        row: Int,
    ): Boolean = modules[column, row] == QrCodeMatrix.PixelType.DarkPixel

    /** [side] pixels in a square, quiet zone included. */
    fun picture(
        mark: Painter,
        side: Int = 1024,
    ): ImageBitmap {
        val bitmap = ImageBitmap(side, side)
        val area = Size(side.toFloat(), side.toFloat())
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), area) { drawCode(this@QrCode, mark) }
        return bitmap
    }
}

/** The library keeps its encoder to itself and shows the result only to the shape of a painter. */
private fun modulesOf(
    text: String,
    level: QrErrorCorrectionLevel,
): QrCodeMatrix {
    var modules = QrCodeMatrix(0)
    val reader =
        object : QrCodeShape {
            override val shapeSizeIncrease = 1f

            override fun QrCodeMatrix.transform(): QrCodeMatrix = also { modules = it }
        }
    QrCodePainter(text, QrOptions(shapes = QrShapes(code = reader), errorCorrectionLevel = level, fourEyed = false))
    return modules
}

/** Empty modules that a code needs around itself. */
private const val QUIET = 4
private const val MARK_SHARE = 0.2f

internal fun DrawScope.drawCode(
    code: QrCode,
    mark: Painter,
) {
    drawRect(Color.White)
    // Whole pixels keep every edge sharp.
    val module = floor(size.minDimension / (code.size + QUIET * 2)).coerceAtLeast(1f)
    val width = module * code.size
    val start = floor((size.minDimension - width) / 2)
    for (row in 0 until code.size) {
        var column = 0
        while (column < code.size) {
            if (!code.isDark(column, row)) {
                column++
                continue
            }
            val from = column
            while (column < code.size && code.isDark(column, row)) column++
            drawRect(OnvoColors.Light.onAction, Offset(start + from * module, start + row * module), Size((column - from) * module, module))
        }
    }
    val disc = width * MARK_SHARE
    drawCircle(Color.White, disc / 2, center)
    val art = disc * 0.88f
    val height = art * mark.intrinsicSize.run { if (width > 0 && height > 0) height / width else 1f }
    inset((size.width - art) / 2, (size.height - height) / 2) { with(mark) { draw(Size(art, height)) } }
}
