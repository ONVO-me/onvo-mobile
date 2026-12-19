package me.onvo.ui.feature.stories

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.onvo.platform.AppContextHolder
import me.onvo.platform.storage.LocalFileReader

internal actual suspend fun decodeStoryImageBitmap(localPath: String): ImageBitmap? =
    withContext(Dispatchers.IO) {
        runCatching {
            val bytes = LocalFileReader().readBytes(localPath) ?: return@runCatching null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            val decoded = if (Build.VERSION.SDK_INT >= 28) {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
                    val (w, h) = storyTargetPixels(info.size.width, info.size.height, maxEdge = 2048)
                    decoder.setTargetSize(w, h)
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } else {
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = 1
                    while (bounds.outWidth / inSampleSize > 2048 || bounds.outHeight / inSampleSize > 2048) {
                        inSampleSize *= 2
                    }
                }
                val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return@runCatching null
                val orientation = runCatching {
                    ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL,
                    )
                }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
                val matrix = Matrix().apply {
                    when (orientation) {
                        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
                        ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
                        ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
                        ExifInterface.ORIENTATION_TRANSPOSE -> {
                            setRotate(90f)
                            postScale(-1f, 1f)
                        }
                        ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
                        ExifInterface.ORIENTATION_TRANSVERSE -> {
                            setRotate(270f)
                            postScale(-1f, 1f)
                        }
                        ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(270f)
                    }
                }
                if (matrix.isIdentity) {
                    raw
                } else {
                    val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
                    if (rotated !== raw) raw.recycle()
                    rotated
                }
            }
            decoded.asImageBitmap()
        }.getOrNull()
    }

internal actual suspend fun writeCroppedStoryJpeg(bitmap: ImageBitmap): String? =
    withContext(Dispatchers.IO) {
        runCatching {
            val context = AppContextHolder.peek() ?: return@runCatching null
            val source = bitmap.asAndroidBitmap()
            val (targetW, targetH) = storyTargetPixels(source.width, source.height, maxEdge = 1440)
            val scaled = if (targetW != source.width || targetH != source.height) {
                Bitmap.createScaledBitmap(source, targetW, targetH, true)
            } else {
                source
            }
            val file = File(context.cacheDir, "onvo-story-${UUID.randomUUID()}.jpg")
            try {
                FileOutputStream(file).use { out ->
                    check(scaled.compress(Bitmap.CompressFormat.JPEG, 85, out))
                }
            } finally {
                if (scaled !== source) scaled.recycle()
            }
            file.absolutePath
        }.getOrNull()
    }
