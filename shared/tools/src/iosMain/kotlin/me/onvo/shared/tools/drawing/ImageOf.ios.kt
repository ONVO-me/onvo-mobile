package me.onvo.shared.tools.drawing

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo

internal actual fun imageOf(
    pixels: IntArray,
    width: Int,
    height: Int,
): ImageBitmap {
    val bytes = ByteArray(pixels.size * 4)
    for (i in pixels.indices) {
        val argb = pixels[i]
        val off = i * 4
        bytes[off] = (argb and 0xFF).toByte() // B
        bytes[off + 1] = ((argb ushr 8) and 0xFF).toByte() // G
        bytes[off + 2] = ((argb ushr 16) and 0xFF).toByte() // R
        bytes[off + 3] = ((argb ushr 24) and 0xFF).toByte() // A
    }
    val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL)
    val bitmap = Bitmap().apply {
        allocPixels(info)
        installPixels(info, bytes, width * 4)
    }
    return bitmap.asComposeImageBitmap()
}
