package me.onvo.ui.common

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

actual fun encodeImageBitmapToJpeg(
    bitmap: ImageBitmap,
    quality: Int,
): ByteArray? =
    try {
        Image.makeFromBitmap(bitmap.asSkiaBitmap())
            .encodeToData(EncodedImageFormat.JPEG, quality.coerceIn(1, 100))
            ?.bytes
    } catch (_: Throwable) {
        null
    }

actual fun encodeImageBitmapToPng(bitmap: ImageBitmap): ByteArray? =
    try {
        Image.makeFromBitmap(bitmap.asSkiaBitmap())
            .encodeToData(EncodedImageFormat.PNG, 100)
            ?.bytes
    } catch (_: Throwable) {
        null
    }
