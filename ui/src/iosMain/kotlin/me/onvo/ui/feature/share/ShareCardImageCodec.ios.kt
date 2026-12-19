package me.onvo.ui.feature.share

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import coil3.Image as CoilImage
import coil3.toBitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image as SkiaImage

internal actual fun ImageBitmap.encodeToPngBytes(): ByteArray? =
    try {
        SkiaImage.makeFromBitmap(asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)?.bytes
    } catch (_: Throwable) {
        null
    }

internal actual fun CoilImage.toComposeImageBitmap(): ImageBitmap? =
    try {
        toBitmap().asComposeImageBitmap()
    } catch (_: Throwable) {
        null
    }
