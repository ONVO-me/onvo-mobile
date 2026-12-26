package me.onvo.feature.compose.picture

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.max

internal actual fun decodePicture(
    bytes: ByteArray,
    longest: Int,
): ImageBitmap? {
    val size = rawSize(bytes) ?: return null
    val options =
        BitmapFactory.Options().apply {
            inSampleSize = 1
            // Halves it as long as the result is still large enough.
            while (max(size.width, size.height) / (inSampleSize * 2) >= longest) inSampleSize *= 2
        }
    val raw =
        try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        } catch (_: OutOfMemoryError) {
            null
        } ?: return null
    val scale = (longest.toFloat() / max(raw.width, raw.height)).coerceAtMost(1f)
    val matrix = orientation(bytes).apply { postScale(scale, scale) }
    if (matrix.isIdentity) return raw.asImageBitmap()
    val upright = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
    if (upright != raw) raw.recycle()
    return upright.asImageBitmap()
}

internal actual fun pictureSize(bytes: ByteArray): IntSize? {
    val size = rawSize(bytes) ?: return null
    return if (isTurned(exif(bytes))) IntSize(size.height, size.width) else size
}

internal actual fun ImageBitmap.encodeJpeg(quality: Int): ByteArray = encoded(Bitmap.CompressFormat.JPEG, quality)

internal actual fun ImageBitmap.encodePng(): ByteArray = encoded(Bitmap.CompressFormat.PNG, 100)

private fun ImageBitmap.encoded(
    format: Bitmap.CompressFormat,
    quality: Int,
): ByteArray = ByteArrayOutputStream().also { asAndroidBitmap().compress(format, quality, it) }.toByteArray()

private fun rawSize(bytes: ByteArray): IntSize? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    return if (bounds.outWidth > 0 && bounds.outHeight > 0) IntSize(bounds.outWidth, bounds.outHeight) else null
}

private fun exif(bytes: ByteArray): Int = try {
    ExifInterface(bytes.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
} catch (_: IOException) {
    // Formats without such notes.
    ExifInterface.ORIENTATION_NORMAL
}

private fun isTurned(orientation: Int): Boolean = orientation in ExifInterface.ORIENTATION_TRANSPOSE..ExifInterface.ORIENTATION_ROTATE_270

private fun orientation(bytes: ByteArray): Matrix = Matrix().apply {
    when (exif(bytes)) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            postRotate(90f)
            postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            postRotate(-90f)
            postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(-90f)
    }
}
