package me.onvo.feature.compose.picture

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.IntSize
import kotlin.math.max
import kotlin.math.roundToInt
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface

internal actual fun decodePicture(
    bytes: ByteArray,
    longest: Int,
): ImageBitmap? {
    val image = read(bytes) ?: return null
    val scale = longest.toFloat() / max(image.width, image.height)
    if (scale >= 1f) return image.toComposeImageBitmap()
    val width = (image.width * scale).roundToInt().coerceAtLeast(1)
    val height = (image.height * scale).roundToInt().coerceAtLeast(1)
    val surface = Surface.makeRasterN32Premul(width, height)
    surface.canvas.drawImageRect(
        image,
        Rect.makeWH(image.width.toFloat(), image.height.toFloat()),
        Rect.makeWH(width.toFloat(), height.toFloat()),
        SamplingMode.LINEAR,
        null,
        true,
    )
    return surface.makeImageSnapshot().toComposeImageBitmap()
}

internal actual fun pictureSize(bytes: ByteArray): IntSize? = read(bytes)?.let { IntSize(it.width, it.height) }

internal actual fun ImageBitmap.encodeJpeg(quality: Int): ByteArray = encoded(EncodedImageFormat.JPEG, quality)

internal actual fun ImageBitmap.encodePng(): ByteArray = encoded(EncodedImageFormat.PNG, 100)

private fun ImageBitmap.encoded(
    format: EncodedImageFormat,
    quality: Int,
): ByteArray = Image.makeFromBitmap(asSkiaBitmap()).encodeToData(format, quality)?.bytes ?: ByteArray(0)

private fun read(bytes: ByteArray): Image? = try {
    Image.makeFromEncoded(bytes)
} catch (_: IllegalArgumentException) {
    null
}
