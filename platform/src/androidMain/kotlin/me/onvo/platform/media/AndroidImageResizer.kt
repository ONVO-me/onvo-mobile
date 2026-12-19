package me.onvo.platform.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AndroidImageResizer : ImageResizer {
    override suspend fun resizeToJpeg(
        bytes: ByteArray,
        maxPixels: Int,
        quality: Float,
    ): ByteArray? = withContext(Dispatchers.Default) {
        if (bytes.isEmpty() || maxPixels <= 0) return@withContext null

        val bounds =
            BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val srcW = bounds.outWidth
        val srcH = bounds.outHeight
        if (srcW <= 0 || srcH <= 0) return@withContext null

        val (targetW, targetH) = computeScaledPixelDimensions(srcW, srcH, maxPixels)
        if (targetW <= 0 || targetH <= 0) return@withContext null

        var sampleSize = 1
        val maxSrc = max(srcW, srcH)
        while (maxSrc / (sampleSize * 2) >= maxPixels) {
            sampleSize *= 2
        }

        val decoded =
            BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sampleSize },
            ) ?: return@withContext null

        val scaled =
            if (decoded.width != targetW || decoded.height != targetH) {
                Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }

        try {
            val out = ByteArrayOutputStream()
            val qualityPct = (quality.coerceIn(0.1f, 1f) * 100f).roundToInt()
            if (!scaled.compress(Bitmap.CompressFormat.JPEG, qualityPct, out)) {
                return@withContext null
            }
            out.toByteArray()
        } finally {
            scaled.recycle()
        }
    }
}

actual class ImageResizerFactory {
    actual fun create(): ImageResizer = AndroidImageResizer()
}
