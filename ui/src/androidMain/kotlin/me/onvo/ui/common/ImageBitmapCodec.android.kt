package me.onvo.ui.common

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import java.io.ByteArrayOutputStream

actual fun encodeImageBitmapToJpeg(
    bitmap: ImageBitmap,
    quality: Int,
): ByteArray? =
    try {
        val out = ByteArrayOutputStream()
        bitmap.asAndroidBitmap().compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(1, 100), out)
        out.toByteArray()
    } catch (_: Throwable) {
        null
    }

actual fun encodeImageBitmapToPng(bitmap: ImageBitmap): ByteArray? =
    try {
        val out = ByteArrayOutputStream()
        bitmap.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, out)
        out.toByteArray()
    } catch (_: Throwable) {
        null
    }
