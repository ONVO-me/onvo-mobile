package me.onvo.platform.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.platform.AppContextHolder

internal actual fun createMediaFiles(): MediaFiles = AndroidMediaFiles(AppContextHolder.require())

internal class AndroidMediaFiles(
    private val context: Context,
) : MediaFiles {
    private val resolver get() = context.contentResolver

    override suspend fun describe(uri: String): PickedMedia? = reading {
        val address = Uri.parse(uri)
        val mime = resolver.getType(address) ?: typeOfFile(address) ?: return@reading null
        when {
            mime.startsWith("image/") -> describePicture(address, mime)
            mime.startsWith("video/") -> describeVideo(address, mime)
            else -> null
        }
    }

    override suspend fun read(
        media: PickedMedia,
        onChunk: suspend (bytes: ByteArray, count: Int) -> Unit,
    ): AppResult<Unit, AppError> = withContext(Dispatchers.IO) {
        try {
            val stream = resolver.openInputStream(Uri.parse(media.uri)) ?: return@withContext gone(media)
            stream.use {
                val buffer = ByteArray(CHUNK)
                while (true) {
                    ensureActive()
                    val count = it.read(buffer)
                    if (count < 0) break
                    if (count > 0) onChunk(buffer, count)
                }
            }
            AppResult.success(Unit)
        } catch (error: IOException) {
            AppResult.failure(AppError.Local.Unknown(error))
        } catch (error: SecurityException) {
            gone(media, error)
        }
    }

    override suspend fun preparePhoto(
        media: PickedMedia,
        spec: PhotoSpec,
        crop: PhotoCrop,
    ): AppResult<PreparedPhoto, AppError> = withContext(Dispatchers.Default) {
        try {
            val drawn =
                draw(Uri.parse(media.uri), spec, crop)
                    ?: return@withContext AppResult.failure(AppError.Local.CorruptedData())
            try {
                ensureActive()
                val bytes =
                    smallEnough(spec) { quality -> jpeg(drawn, quality) }
                        ?: return@withContext AppResult.failure(AppError.Local.CorruptedData())
                val file = keep(bytes, "image/jpeg") ?: return@withContext AppResult.failure(AppError.Local.DiskFull())
                AppResult.success(PreparedPhoto(bytes, drawn.width, drawn.height, file))
            } finally {
                drawn.recycle()
            }
        } catch (error: IOException) {
            AppResult.failure(AppError.Local.Unknown(error))
        } catch (error: SecurityException) {
            gone(media, error)
        } catch (error: IllegalArgumentException) {
            AppResult.failure(AppError.Local.CorruptedData(error))
        } catch (error: OutOfMemoryError) {
            AppResult.failure(AppError.Local.Unknown(error))
        }
    }

    override suspend fun keep(
        bytes: ByteArray,
        mimeType: String,
    ): PickedMedia? = reading {
        val file = File(folder(PICKS), safeFileName(UUID.randomUUID().toString(), mimeType))
        file.writeBytes(bytes)
        val uri = Uri.fromFile(file)
        if (mimeType.startsWith("video/")) describeVideo(uri, mimeType) else describePicture(uri, mimeType)
    }

    override fun newCameraFile(): CameraFile? = try {
        val file = File(folder(CAMERA), "${UUID.randomUUID()}.jpg")
        CameraFile(OnvoFileProvider.uriFor(context, file).toString())
    } catch (_: IllegalArgumentException) {
        null
    }

    override suspend fun copyVideoToTemp(uri: String): String? = reading {
        val address = Uri.parse(uri)
        val mime = resolver.getType(address) ?: typeOfFile(address) ?: "video/mp4"
        val ext = if (mime == "video/quicktime") "mov" else "mp4"
        val out = File(folder(PICKS), "onvo-video-${UUID.randomUUID()}.$ext")
        val input = resolver.openInputStream(address) ?: return@reading null
        input.use { src -> out.outputStream().use { dst -> src.copyTo(dst, CHUNK) } }
        out.absolutePath
    }

    override suspend fun deleteFile(path: String) {
        reading {
            File(path).delete()
            Unit
        }
    }

    override suspend fun clean() {
        reading {
            val old = System.currentTimeMillis() - KEEP_MILLIS
            for (name in listOf(PICKS, CAMERA, OnvoFileProvider.SHARED)) {
                folder(name).listFiles()?.filter { it.lastModified() < old }?.forEach { it.deleteRecursively() }
            }
        }
    }

    // Drawing

    /**
     * Draws the wanted part upright. Only that part is read, at about the size of the result, so a
     * large photo never is in memory as a whole.
     */
    private fun draw(
        uri: Uri,
        spec: PhotoSpec,
        crop: PhotoCrop,
    ): Bitmap? {
        val stored = bounds(uri) ?: return null
        val turn = Turn.of(exif(uri), crop.quarterTurns)
        val (seenWidth, seenHeight) = if (turn.swapsSides) stored.second to stored.first else stored
        val part = crop.pixels(seenWidth, seenHeight)
        val (width, height) = fittedSize(part[2], part[3], spec.maxPixels)

        // From the pixels as they are stored to the pixels as they are seen.
        val toSeen = turn.matrix(stored.first, stored.second)
        val fromSeen = Matrix().also { toSeen.invert(it) }
        val wanted =
            android.graphics
                .RectF(
                    part[0].toFloat(),
                    part[1].toFloat(),
                    (part[0] + part[2]).toFloat(),
                    (part[1] + part[3]).toFloat(),
                ).also { fromSeen.mapRect(it) }
        val region = Rect().also { wanted.roundOut(it) }
        if (!region.intersect(0, 0, stored.first, stored.second)) return null

        val sample = sampleSize(maxOf(region.width(), region.height()), maxOf(width, height))
        val (source, origin, scale) = readPart(uri, region, sample, stored) ?: return null
        try {
            val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(result)
            // JPEG has no transparency, and clear parts would turn black.
            canvas.drawColor(Color.WHITE)
            canvas.scale(width.toFloat() / part[2], height.toFloat() / part[3])
            canvas.translate(-part[0].toFloat(), -part[1].toFloat())
            canvas.concat(toSeen)
            canvas.translate(origin.left.toFloat(), origin.top.toFloat())
            canvas.scale(scale.first, scale.second)
            canvas.drawBitmap(source, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            return result
        } finally {
            source.recycle()
        }
    }

    /** A read bitmap, where it stands in the stored picture, and how far it has to be enlarged. */
    private data class Part(
        val bitmap: Bitmap,
        val origin: Rect,
        val scale: Pair<Float, Float>,
    )

    private fun readPart(
        uri: Uri,
        region: Rect,
        sample: Int,
        stored: Pair<Int, Int>,
    ): Part? {
        val options =
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
        val isWhole = region.width() == stored.first && region.height() == stored.second
        if (!isWhole) {
            val bitmap =
                regionDecoder(uri)?.let { decoder ->
                    try {
                        decoder.decodeRegion(region, options)
                    } finally {
                        decoder.recycle()
                    }
                }
            if (bitmap != null) return part(bitmap, region)
        }
        // Not every format can be read in parts.
        val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        return part(bitmap, Rect(0, 0, stored.first, stored.second))
    }

    private fun part(
        bitmap: Bitmap,
        region: Rect,
    ) = Part(bitmap, region, region.width().toFloat() / bitmap.width to region.height().toFloat() / bitmap.height)

    @Suppress("DEPRECATION")
    private fun regionDecoder(uri: Uri): BitmapRegionDecoder? = try {
        resolver.openInputStream(uri)?.use { BitmapRegionDecoder.newInstance(it, false) }
    } catch (_: IOException) {
        null
    }

    private fun jpeg(
        bitmap: Bitmap,
        quality: Int,
    ): ByteArray? {
        val out = ByteArrayOutputStream()
        return if (bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)) out.toByteArray() else null
    }

    // Facts about a file

    private fun describePicture(
        uri: Uri,
        mime: String,
    ): PickedMedia? {
        val stored = bounds(uri) ?: return null
        val swaps = Turn.of(exif(uri), 0).swapsSides
        return PickedMedia(
            uri = uri.toString(),
            kind = MediaKind.Image,
            mimeType = mime,
            width = if (swaps) stored.second else stored.first,
            height = if (swaps) stored.first else stored.second,
            sizeBytes = sizeOf(uri),
        )
    }

    private fun describeVideo(
        uri: Uri,
        mime: String,
    ): PickedMedia? {
        val facts = MediaMetadataRetriever()
        return try {
            facts.setDataSource(context, uri)

            fun number(key: Int) = facts.extractMetadata(key)?.toLongOrNull()
            val width = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toInt() ?: 0
            val height = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toInt() ?: 0
            val isOnItsSide = (number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) ?: 0) % 180 != 0L
            PickedMedia(
                uri = uri.toString(),
                kind = MediaKind.Video,
                mimeType = mime,
                width = if (isOnItsSide) height else width,
                height = if (isOnItsSide) width else height,
                sizeBytes = sizeOf(uri),
                durationMillis = number(MediaMetadataRetriever.METADATA_KEY_DURATION),
            )
        } catch (_: RuntimeException) {
            // The retriever throws bare runtime exceptions for files it cannot read.
            null
        } finally {
            facts.release()
        }
    }

    private fun bounds(uri: Uri): Pair<Int, Int>? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        return if (options.outWidth > 0 && options.outHeight > 0) options.outWidth to options.outHeight else null
    }

    private fun exif(uri: Uri): Int = try {
        resolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL
    } catch (_: IOException) {
        ExifInterface.ORIENTATION_NORMAL
    }

    private fun sizeOf(uri: Uri): Long? {
        if (uri.scheme == "file") return uri.path?.let(::File)?.length()
        return resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null
        }
    }

    private fun typeOfFile(uri: Uri): String? = android.webkit.MimeTypeMap
        .getSingleton()
        .getMimeTypeFromExtension(uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase())

    private fun folder(name: String): File = File(context.cacheDir, name).apply { mkdirs() }

    private fun gone(
        media: PickedMedia,
        cause: Throwable? = null,
    ) = AppResult.failure(AppError.Local.NotFound(media.kind.name, cause))

    /** Null for files that are gone or that the app may not read any more. */
    private suspend fun <T> reading(block: () -> T?): T? = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    private companion object {
        const val CHUNK = 64 * 1024
        const val PICKS = "picks"
        const val CAMERA = "camera"
        const val KEEP_MILLIS = 24L * 60 * 60 * 1000
    }
}

/** How a stored picture is turned before anybody sees it: by the camera, then by the person. */
internal class Turn private constructor(
    private val quarterTurnsRight: Int,
    private val isMirrored: Boolean,
) {
    val swapsSides: Boolean get() = quarterTurnsRight % 2 != 0

    /** Moves stored pixels to where they are seen, with the top left corner at 0, 0. */
    fun matrix(
        width: Int,
        height: Int,
    ): Matrix = Matrix().apply {
        if (isMirrored) {
            postScale(-1f, 1f)
            postTranslate(width.toFloat(), 0f)
        }
        postRotate(quarterTurnsRight * 90f)
        when (quarterTurnsRight) {
            1 -> postTranslate(height.toFloat(), 0f)
            2 -> postTranslate(width.toFloat(), height.toFloat())
            3 -> postTranslate(0f, width.toFloat())
        }
    }

    companion object {
        /** @param left quarter turns to the left that the person added. */
        fun of(
            exif: Int,
            left: Int,
        ): Turn {
            val (right, isMirrored) =
                when (exif) {
                    ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> 0 to true
                    ExifInterface.ORIENTATION_ROTATE_180 -> 2 to false
                    ExifInterface.ORIENTATION_FLIP_VERTICAL -> 2 to true
                    ExifInterface.ORIENTATION_TRANSPOSE -> 3 to true
                    ExifInterface.ORIENTATION_ROTATE_90 -> 1 to false
                    ExifInterface.ORIENTATION_TRANSVERSE -> 1 to true
                    ExifInterface.ORIENTATION_ROTATE_270 -> 3 to false
                    else -> 0 to false
                }
            return Turn(((right - left) % 4 + 4) % 4, isMirrored)
        }
    }
}
