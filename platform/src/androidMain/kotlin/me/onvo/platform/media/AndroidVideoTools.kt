package me.onvo.platform.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import me.onvo.platform.AppContextHolder

internal actual fun createVideoTools(): VideoTools = AndroidVideoTools(AppContextHolder.require())

private class AndroidVideoTools(
    private val context: Context,
) : VideoTools {
    private val main = Handler(Looper.getMainLooper())

    override suspend fun inspect(path: String): VideoFacts? = withContext(Dispatchers.IO) {
        val file = File(path)
        if (!file.isFile || file.length() <= 0L) return@withContext null
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: return@withContext null
            val durationSec = durMs / 1000.0
            if (!durationSec.isFinite() || durationSec <= 0.1) return@withContext null
            val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val sideways = rot % 180 != 0
            val w = if (sideways) rawH else rawW
            val h = if (sideways) rawW else rawH
            if (w <= 0 || h <= 0) return@withContext null
            val lower = file.name.lowercase()
            val mime = if (lower.endsWith(".mov")) "video/quicktime" else "video/mp4"
            VideoFacts(durationSec, w, h, file.length(), mime, file.name)
        } catch (_: RuntimeException) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    override suspend fun frame(
        path: String,
        atSeconds: Double,
        maxPixels: Int,
    ): ByteArray? = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(path)
            extractJpeg(retriever, (atSeconds.coerceAtLeast(0.0) * 1_000_000.0).toLong(), maxPixels)
        } catch (_: RuntimeException) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    override suspend fun thumbnails(
        path: String,
        count: Int,
        maxPixels: Int,
    ): List<ByteArray> = withContext(Dispatchers.IO) {
        if (count <= 0) return@withContext emptyList()
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(path)
            val durUs = (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) * 1000L
            if (durUs <= 0L) return@withContext emptyList()
            buildList {
                for (i in 0 until count) {
                    ensureActive()
                    val atUs = (durUs * (i + 0.5) / count).toLong().coerceAtLeast(0L)
                    extractJpeg(retriever, atUs, maxPixels)?.let(::add)
                }
            }
        } catch (_: RuntimeException) {
            emptyList()
        } finally {
            runCatching { retriever.release() }
        }
    }

    override suspend fun trim(
        path: String,
        startSec: Double,
        endSec: Double,
    ): String {
        val out = tempOut("trim")
        try {
            runTransform(path, out, startSec, endSec, shortSide = null, onProgress = {})
            if (!out.isFile || out.length() <= 0L) throw VideoFailure(VideoProblem.Unreadable)
            return out.absolutePath
        } catch (t: Throwable) {
            out.delete()
            if (t is VideoFailure) throw t
            throw VideoFailure(VideoProblem.Unreadable, t)
        }
    }

    override suspend fun shrink(
        path: String,
        rules: VideoShrinkRules,
        facts: VideoFacts,
        startSec: Double?,
        endSec: Double?,
        onProgress: (Float) -> Unit,
    ): String {
        val cap = maxOf(480, rules.height)
        val sourceShort = maxOf(480, min(facts.width, facts.height))
        val ladder = listOf(1080, 720, 540, 480).filter { it <= cap && it <= sourceShort }.ifEmpty { listOf(480) }
        for (target in ladder) {
            val out = tempOut("shrink-$target")
            try {
                runTransform(path, out, startSec, endSec, shortSide = target, onProgress = onProgress)
                if (out.isFile && out.length() in 1L..rules.maxBytes) return out.absolutePath
                out.delete()
            } catch (t: Throwable) {
                out.delete()
                if (t is kotlinx.coroutines.CancellationException) throw t
            }
        }
        throw VideoFailure(VideoProblem.TooLarge)
    }

    private suspend fun runTransform(
        inputPath: String,
        outputFile: File,
        startSec: Double?,
        endSec: Double?,
        shortSide: Int?,
        onProgress: (Float) -> Unit,
    ) = suspendCancellableCoroutine<Unit> { cont ->
        main.post {
            try {
                val itemBuilder = MediaItem.Builder().setUri(Uri.fromFile(File(inputPath)))
                if (startSec != null && endSec != null && endSec > startSec) {
                    itemBuilder.setClippingConfiguration(
                        MediaItem.ClippingConfiguration
                            .Builder()
                            .setStartPositionMs((startSec * 1000.0).toLong().coerceAtLeast(0L))
                            .setEndPositionMs((endSec * 1000.0).toLong())
                            .build(),
                    )
                }
                val videoEffects =
                    if (shortSide != null) {
                        listOf<Effect>(Presentation.createForShortSide(shortSide))
                    } else {
                        emptyList()
                    }
                val edited =
                    EditedMediaItem
                        .Builder(itemBuilder.build())
                        .setEffects(Effects(emptyList(), videoEffects))
                        .build()
                val holder = ProgressHolder()
                var poll: Runnable? = null
                val transformer =
                    Transformer
                        .Builder(context)
                        .addListener(
                            object : Transformer.Listener {
                                override fun onCompleted(
                                    composition: Composition,
                                    exportResult: ExportResult,
                                ) {
                                    poll?.let(main::removeCallbacks)
                                    onProgress(1f)
                                    if (cont.isActive) cont.resume(Unit)
                                }

                                override fun onError(
                                    composition: Composition,
                                    exportResult: ExportResult,
                                    exportException: ExportException,
                                ) {
                                    poll?.let(main::removeCallbacks)
                                    if (cont.isActive) cont.resumeWithException(VideoFailure(VideoProblem.Unreadable, exportException))
                                }
                            },
                        ).build()
                poll =
                    object : Runnable {
                        override fun run() {
                            if (!cont.isActive) return
                            if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                                onProgress((holder.progress / 100f).coerceIn(0f, 0.99f))
                            }
                            main.postDelayed(this, 250L)
                        }
                    }
                cont.invokeOnCancellation {
                    main.post {
                        poll?.let(main::removeCallbacks)
                        runCatching { transformer.cancel() }
                    }
                }
                transformer.start(edited, outputFile.absolutePath)
                main.postDelayed(poll, 250L)
            } catch (t: Throwable) {
                if (cont.isActive) cont.resumeWithException(VideoFailure(VideoProblem.Unreadable, t))
            }
        }
    }

    private fun extractJpeg(
        retriever: MediaMetadataRetriever,
        timeUs: Long,
        maxPixels: Int,
    ): ByteArray? {
        val raw =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, maxPixels, maxPixels)
            } else {
                retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } ?: return null
        val bitmap =
            if (maxOf(raw.width, raw.height) > maxPixels) {
                val scale = maxPixels.toFloat() / maxOf(raw.width, raw.height)
                val scaled =
                    Bitmap.createScaledBitmap(
                        raw,
                        maxOf(1, (raw.width * scale).toInt()),
                        maxOf(1, (raw.height * scale).toInt()),
                        true,
                    )
                if (scaled !== raw) raw.recycle()
                scaled
            } else {
                raw
            }
        return try {
            val out = ByteArrayOutputStream()
            if (bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)) out.toByteArray() else null
        } finally {
            bitmap.recycle()
        }
    }

    private fun tempOut(tag: String): File {
        val dir = File(context.cacheDir, "picks").apply { mkdirs() }
        return File(dir, "onvo-$tag-${UUID.randomUUID()}.mp4")
    }
}
