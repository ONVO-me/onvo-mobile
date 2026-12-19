package me.onvo.ui.common

import androidx.compose.ui.graphics.ImageBitmap

/** Encodes [bitmap] to JPEG bytes at the given [quality] (1..100). */
expect fun encodeImageBitmapToJpeg(
    bitmap: ImageBitmap,
    quality: Int = 88,
): ByteArray?

/** Encodes [bitmap] to lossless PNG bytes. */
expect fun encodeImageBitmapToPng(bitmap: ImageBitmap): ByteArray?
