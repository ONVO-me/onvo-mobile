package me.onvo.platform.picture

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

actual fun pictureEncoder(): PictureEncoder = AndroidPictureEncoder

private object AndroidPictureEncoder : PictureEncoder {
    override suspend fun jpeg(
        picture: ByteArray,
        maxPixels: Int,
        maxBytes: Int,
    ): ByteArray? = withContext(Dispatchers.Default) {
        val decoded = decode(picture, maxPixels) ?: return@withContext null
        val drawn = decoded.upright(orientation(picture), maxPixels)
        if (drawn !== decoded) decoded.recycle()
        val file =
            JPEG_QUALITIES.firstNotNullOfOrNull { quality ->
                ensureActive()
                val out = ByteArrayOutputStream()
                if (drawn.compress(Bitmap.CompressFormat.JPEG, quality, out) && out.size() <= maxBytes) out.toByteArray() else null
            }
        drawn.recycle()
        file
    }

    /** Never the whole photo: twelve megapixels would need 48 MB. */
    private fun decode(
        picture: ByteArray,
        maxPixels: Int,
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(picture, 0, picture.size, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        if (longest <= 0) return null
        var sample = 1
        while (longest / (sample * 2) >= maxPixels) sample *= 2
        return try {
            BitmapFactory.decodeByteArray(picture, 0, picture.size, BitmapFactory.Options().apply { inSampleSize = sample })
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    private fun orientation(picture: ByteArray): Int = try {
        ExifInterface(ByteArrayInputStream(picture))
            .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } catch (_: IOException) {
        ExifInterface.ORIENTATION_NORMAL
    }

    private fun Bitmap.upright(
        orientation: Int,
        maxPixels: Int,
    ): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)

            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)

            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)

            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }

            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)

            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }

            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        }
        val ratio = minOf(1f, maxPixels / maxOf(width, height).toFloat())
        if (matrix.isIdentity && ratio == 1f && !hasAlpha()) return this
        matrix.postScale(ratio, ratio)
        val area = RectF(0f, 0f, width.toFloat(), height.toFloat())
        matrix.mapRect(area)
        matrix.postTranslate(-area.left, -area.top)
        val result =
            Bitmap.createBitmap(
                area.width().roundToInt().coerceAtLeast(1),
                area.height().roundToInt().coerceAtLeast(1),
                Bitmap.Config.ARGB_8888,
            )
        // JPEG has no transparency, and clear parts would turn black.
        Canvas(result).apply {
            drawColor(Color.WHITE)
            drawBitmap(this@upright, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        }
        return result
    }
}
