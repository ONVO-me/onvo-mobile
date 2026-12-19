package me.onvo.ui.common

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

actual fun encodeImageBitmapToJpeg(
    bitmap: ImageBitmap,
    quality: Int,
): ByteArray? = encodeSkia(bitmap, EncodedImageFormat.JPEG, quality.coerceIn(1, 100))

actual fun encodeImageBitmapToPng(bitmap: ImageBitmap): ByteArray? =
    encodeSkia(bitmap, EncodedImageFormat.PNG, 100)

private fun encodeSkia(
    bitmap: ImageBitmap,
    format: EncodedImageFormat,
    quality: Int,
): ByteArray? =
    try {
        val image = Image.makeFromBitmap(bitmap.asSkiaBitmap())
        try {
            val data = image.encodeToData(format, quality) ?: return null
            try {
                data.bytes
            } finally {
                data.close()
            }
        } finally {
            image.close()
        }
    } catch (_: Throwable) {
        null
    }
