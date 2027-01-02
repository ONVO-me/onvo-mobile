@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package me.onvo.platform.media

import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.AVFoundation.AVAssetExportPreset1280x720
import platform.AVFoundation.AVAssetExportPreset1920x1080
import platform.AVFoundation.AVAssetExportPreset640x480
import platform.AVFoundation.AVAssetExportPreset960x540
import platform.AVFoundation.AVAssetExportPresetPassthrough
import platform.AVFoundation.AVAssetExportSession
import platform.AVFoundation.AVAssetExportSessionStatusCompleted
import platform.AVFoundation.AVAssetImageGenerator
import platform.AVFoundation.AVAssetTrack
import platform.AVFoundation.AVFileTypeMPEG4
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVMetadataItemFilter
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.duration
import platform.AVFoundation.metadataItemFilter
import platform.AVFoundation.naturalSize
import platform.AVFoundation.preferredTransform
import platform.AVFoundation.timeRange
import platform.AVFoundation.tracksWithMediaType
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGSizeApplyAffineTransform
import platform.CoreGraphics.CGSizeMake
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMakeWithSeconds
import platform.CoreMedia.CMTimeRangeFromTimeToTime
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSNumber
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.posix.memcpy

internal actual fun createVideoTools(): VideoTools = IosVideoTools()

private class IosVideoTools : VideoTools {
    override suspend fun inspect(path: String): VideoFacts? = withContext(Dispatchers.Default) {
        val clean = path.removePrefix("file://")
        val fm = NSFileManager.defaultManager
        val attrs = fm.attributesOfItemAtPath(clean, error = null) ?: return@withContext null
        val bytes = (attrs[NSFileSize] as? NSNumber)?.longLongValue ?: 0L
        if (bytes <= 0L) return@withContext null
        val asset = AVURLAsset(uRL = NSURL.fileURLWithPath(clean), options = null)
        val durationSec = CMTimeGetSeconds(asset.duration)
        if (!durationSec.isFinite() || durationSec <= 0.1) return@withContext null
        val track = asset.tracksWithMediaType(AVMediaTypeVideo).firstOrNull() as? AVAssetTrack ?: return@withContext null
        val (w, h) =
            CGSizeApplyAffineTransform(track.naturalSize, track.preferredTransform).useContents {
                abs(width).roundToInt() to abs(height).roundToInt()
            }
        if (w <= 0 || h <= 0) return@withContext null
        val name = clean.substringAfterLast('/')
        val mime = if (name.lowercase().endsWith(".mov")) "video/quicktime" else "video/mp4"
        VideoFacts(durationSec, w, h, bytes, mime, name)
    }

    override suspend fun frame(
        path: String,
        atSeconds: Double,
        maxPixels: Int,
    ): ByteArray? = withContext(Dispatchers.Default) {
        val asset = AVURLAsset(uRL = NSURL.fileURLWithPath(path.removePrefix("file://")), options = null)
        val gen =
            AVAssetImageGenerator(asset = asset).apply {
                appliesPreferredTrackTransform = true
                maximumSize = CGSizeMake(maxPixels.toDouble(), maxPixels.toDouble())
            }
        val cg =
            gen.copyCGImageAtTime(
                CMTimeMakeWithSeconds(atSeconds.coerceAtLeast(0.0), preferredTimescale = 600),
                actualTime = null,
                error = null,
            ) ?: return@withContext null
        try {
            UIImageJPEGRepresentation(UIImage.imageWithCGImage(cg), 0.82)?.toBytes()
        } finally {
            CGImageRelease(cg)
        }
    }

    override suspend fun thumbnails(
        path: String,
        count: Int,
        maxPixels: Int,
    ): List<ByteArray> = withContext(Dispatchers.Default) {
        if (count <= 0) return@withContext emptyList()
        val facts = inspect(path) ?: return@withContext emptyList()
        val asset = AVURLAsset(uRL = NSURL.fileURLWithPath(path.removePrefix("file://")), options = null)
        val gen =
            AVAssetImageGenerator(asset = asset).apply {
                appliesPreferredTrackTransform = true
                maximumSize = CGSizeMake(maxPixels.toDouble(), maxPixels.toDouble())
            }
        buildList {
            for (i in 0 until count) {
                ensureActive()
                val at = facts.durationSec * (i + 0.5) / count
                val cg =
                    gen.copyCGImageAtTime(
                        CMTimeMakeWithSeconds(at, preferredTimescale = 600),
                        actualTime = null,
                        error = null,
                    ) ?: continue
                try {
                    UIImageJPEGRepresentation(UIImage.imageWithCGImage(cg), 0.72)?.toBytes()?.let(::add)
                } finally {
                    CGImageRelease(cg)
                }
            }
        }
    }

    override suspend fun trim(
        path: String,
        startSec: Double,
        endSec: Double,
    ): String {
        val preset = AVAssetExportPresetPassthrough ?: throw VideoFailure(VideoProblem.Unreadable)
        val out = tempOut("trim")
        try {
            export(path, out, preset, startSec, endSec, onProgress = {})
            return out
        } catch (t: Throwable) {
            NSFileManager.defaultManager.removeItemAtPath(out, error = null)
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
        val allPresets =
            listOfNotNull(
                AVAssetExportPreset1920x1080?.let { 1080 to it },
                AVAssetExportPreset1280x720?.let { 720 to it },
                AVAssetExportPreset960x540?.let { 540 to it },
                AVAssetExportPreset640x480?.let { 480 to it },
            )
        val presets =
            allPresets
                .filter { it.first <= cap && it.first <= sourceShort }
                .ifEmpty { allPresets.takeLast(1) }
        val fm = NSFileManager.defaultManager
        for ((size, preset) in presets) {
            val out = tempOut("shrink-$size")
            try {
                export(path, out, preset, startSec, endSec, onProgress)
                val len = (fm.attributesOfItemAtPath(out, error = null)?.get(NSFileSize) as? NSNumber)?.longLongValue ?: 0L
                if (len in 1L..rules.maxBytes) return out
                fm.removeItemAtPath(out, error = null)
            } catch (t: Throwable) {
                fm.removeItemAtPath(out, error = null)
                if (t is CancellationException) throw t
            }
        }
        throw VideoFailure(VideoProblem.TooLarge)
    }

    private suspend fun export(
        inputPath: String,
        outputPath: String,
        preset: String,
        startSec: Double?,
        endSec: Double?,
        onProgress: (Float) -> Unit,
    ) = withContext(Dispatchers.Default) {
        val asset = AVURLAsset(uRL = NSURL.fileURLWithPath(inputPath.removePrefix("file://")), options = null)
        val session =
            AVAssetExportSession.exportSessionWithAsset(asset = asset, presetName = preset)
                ?: throw VideoFailure(VideoProblem.Unreadable)
        session.outputURL = NSURL.fileURLWithPath(outputPath)
        session.outputFileType = AVFileTypeMPEG4
        session.shouldOptimizeForNetworkUse = true
        session.metadataItemFilter = AVMetadataItemFilter.metadataItemFilterForSharing()
        if (startSec != null && endSec != null && endSec > startSec) {
            session.timeRange =
                CMTimeRangeFromTimeToTime(
                    start = CMTimeMakeWithSeconds(startSec.coerceAtLeast(0.0), preferredTimescale = 600),
                    end = CMTimeMakeWithSeconds(endSec, preferredTimescale = 600),
                )
        }
        val progressJob =
            launch {
                while (true) {
                    delay(250L)
                    onProgress(session.progress.coerceIn(0f, 0.99f))
                }
            }
        try {
            suspendCancellableCoroutine<Unit> { cont ->
                cont.invokeOnCancellation { session.cancelExport() }
                session.exportAsynchronouslyWithCompletionHandler {
                    if (!cont.isActive) return@exportAsynchronouslyWithCompletionHandler
                    if (session.status == AVAssetExportSessionStatusCompleted) {
                        onProgress(1f)
                        cont.resume(Unit)
                    } else {
                        cont.resumeWithException(VideoFailure(VideoProblem.Unreadable))
                    }
                }
            }
        } finally {
            progressJob.cancel()
        }
    }

    private fun tempOut(tag: String): String {
        val dir = "${NSTemporaryDirectory().trimEnd('/')}/onvo-media"
        NSFileManager.defaultManager.createDirectoryAtPath(dir, true, null, null)
        return "$dir/onvo-$tag-${NSUUID().UUIDString}.mp4"
    }
}

private fun NSData.toBytes(): ByteArray {
    val len = length.toInt()
    if (len <= 0) return ByteArray(0)
    val out = ByteArray(len)
    out.usePinned { pinned -> memcpy(pinned.addressOf(0), bytes, length) }
    return out
}
