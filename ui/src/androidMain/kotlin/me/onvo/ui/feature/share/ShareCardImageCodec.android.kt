package me.onvo.ui.feature.share

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import coil3.Image as CoilImage
import coil3.toBitmap
import java.io.ByteArrayOutputStream

internal actual fun ImageBitmap.encodeToPngBytes(): ByteArray? =
    try {
        val out = ByteArrayOutputStream()
        asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, out)
        out.toByteArray()
    } catch (_: Throwable) {
        null
    }

internal actual fun CoilImage.toComposeImageBitmap(): ImageBitmap? =
    try {
        toBitmap().asImageBitmap()
    } catch (_: Throwable) {
        null
    }
