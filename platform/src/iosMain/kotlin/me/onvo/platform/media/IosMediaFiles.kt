@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package me.onvo.platform.media

import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.allocArrayOf
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.platform.system.topMostViewController
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.AVAssetTrack
import platform.AVFoundation.duration
import platform.AVFoundation.naturalSize
import platform.AVFoundation.preferredTransform
import platform.AVFoundation.tracksWithMediaType
import platform.CoreGraphics.CGContextRotateCTM
import platform.CoreGraphics.CGContextTranslateCTM
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeApplyAffineTransform
import platform.CoreGraphics.CGSizeMake
import platform.CoreMedia.CMTimeGetSeconds
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile
import platform.Photos.PHAccessLevelAddOnly
import platform.Photos.PHAssetChangeRequest
import platform.Photos.PHAuthorizationStatusAuthorized
import platform.Photos.PHAuthorizationStatusDenied
import platform.Photos.PHAuthorizationStatusLimited
import platform.Photos.PHAuthorizationStatusRestricted
import platform.Photos.PHPhotoLibrary
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.UIKit.UIColor
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsImageRendererFormat
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.posix.memcpy

private class IosMediaFiles : MediaFiles {
    private fun workDir(): String {
        val dir = "${NSTemporaryDirectory().trimEnd('/')}/onvo-media"
        NSFileManager.defaultManager.createDirectoryAtPath(dir, true, null, null)
        return dir
    }

    private fun pathOf(uri: String): String =
        if (uri.startsWith("file://")) NSURL.URLWithString(uri)?.path ?: uri.removePrefix("file://") else uri

    override suspend fun describe(uri: String): PickedMedia? = withContext(Dispatchers.Default) {
        val path = pathOf(uri)
        val data = NSData.dataWithContentsOfFile(path) ?: return@withContext null
        val lower = path.lowercase()
        val isVideo = lower.endsWith(".mp4") || lower.endsWith(".mov") || lower.endsWith(".m4v")
        if (isVideo) {
            val url = NSURL.fileURLWithPath(path)
            val asset = AVURLAsset(uRL = url, options = null)
            val durSec = CMTimeGetSeconds(asset.duration)
            val durMs = if (durSec.isFinite() && durSec > 0.0) (durSec * 1000.0).toLong() else null
            val track = asset.tracksWithMediaType(AVMediaTypeVideo).firstOrNull() as? AVAssetTrack
            val (w, h) =
                track?.let {
                    CGSizeApplyAffineTransform(it.naturalSize, it.preferredTransform).useContents {
                        abs(width).roundToInt() to abs(height).roundToInt()
                    }
                } ?: (0 to 0)
            return@withContext PickedMedia(
                uri = uri,
                kind = MediaKind.Video,
                mimeType = if (lower.endsWith(".mov")) "video/quicktime" else "video/mp4",
                width = w,
                height = h,
                sizeBytes = data.length.toLong(),
                durationMillis = durMs,
            )
        }
        val image = UIImage.imageWithData(data) ?: return@withContext null
        val (w, h) = image.size.useContents { (width * image.scale).roundToInt() to (height * image.scale).roundToInt() }
        val mime =
            when {
                lower.endsWith(".png") -> "image/png"
                lower.endsWith(".webp") -> "image/webp"
                lower.endsWith(".gif") -> "image/gif"
                lower.endsWith(".heic") || lower.endsWith(".heif") -> "image/heic"
                else -> "image/jpeg"
            }
        PickedMedia(
            uri = uri,
            kind = MediaKind.Image,
            mimeType = mime,
            width = w,
            height = h,
            sizeBytes = data.length.toLong(),
        )
    }

    override suspend fun read(
        media: PickedMedia,
        onChunk: suspend (bytes: ByteArray, count: Int) -> Unit,
    ): AppResult<Unit, AppError> = withContext(Dispatchers.Default) {
        val data =
            NSData.dataWithContentsOfFile(pathOf(media.uri))
                ?: return@withContext AppResult.failure(AppError.Unknown(IllegalStateException("Could not read file")))
        val bytes = data.toByteArray()
        val chunkSize = 64 * 1024
        var offset = 0
        val buf = ByteArray(chunkSize)
        while (offset < bytes.size) {
            val count = minOf(chunkSize, bytes.size - offset)
            bytes.copyInto(buf, destinationOffset = 0, startIndex = offset, endIndex = offset + count)
            onChunk(buf, count)
            offset += count
        }
        AppResult.success(Unit)
    }

    override suspend fun preparePhoto(
        media: PickedMedia,
        spec: PhotoSpec,
        crop: PhotoCrop,
    ): AppResult<PreparedPhoto, AppError> = withContext(Dispatchers.Default) {
        val data =
            NSData.dataWithContentsOfFile(pathOf(media.uri))
                ?: return@withContext AppResult.failure(AppError.Unknown(IllegalStateException("Could not read photo")))
        val source =
            UIImage.imageWithData(data)
                ?: return@withContext AppResult.failure(AppError.Unknown(IllegalStateException("Could not decode photo")))
        val (rawW, rawH) = source.size.useContents { (width * source.scale).roundToInt() to (height * source.scale).roundToInt() }
        if (rawW <= 0 || rawH <= 0) return@withContext AppResult.failure(AppError.Unknown(IllegalStateException("Empty photo")))

        val turns = ((crop.quarterTurns % 4) + 4) % 4
        val rotatedW = if (turns % 2 == 1) rawH else rawW
        val rotatedH = if (turns % 2 == 1) rawW else rawH
        val format =
            UIGraphicsImageRendererFormat.defaultFormat().apply {
                scale = 1.0
                opaque = true
            }
        val upright =
            if (turns == 0) {
                source
            } else {
                UIGraphicsImageRenderer(size = CGSizeMake(rotatedW.toDouble(), rotatedH.toDouble()), format = format).imageWithActions { ctx ->
                    val cg = ctx?.CGContext ?: return@imageWithActions
                    UIColor.whiteColor.setFill()
                    ctx.fillRect(CGRectMake(0.0, 0.0, rotatedW.toDouble(), rotatedH.toDouble()))
                    CGContextTranslateCTM(cg, rotatedW / 2.0, rotatedH / 2.0)
                    CGContextRotateCTM(cg, -turns * (PI / 2.0))
                    source.drawInRect(CGRectMake(-rawW / 2.0, -rawH / 2.0, rawW.toDouble(), rawH.toDouble()))
                }
            }

        val rect = crop.pixels(rotatedW, rotatedH)
        val (outW, outH) = fittedSize(rect[2], rect[3], spec.maxPixels)
        val scaleX = outW.toDouble() / rect[2].toDouble()
        val scaleY = outH.toDouble() / rect[3].toDouble()
        val finalImage =
            UIGraphicsImageRenderer(size = CGSizeMake(outW.toDouble(), outH.toDouble()), format = format).imageWithActions { ctx ->
                UIColor.whiteColor.setFill()
                ctx?.fillRect(CGRectMake(0.0, 0.0, outW.toDouble(), outH.toDouble()))
                upright.drawInRect(
                    CGRectMake(
                        -rect[0] * scaleX,
                        -rect[1] * scaleY,
                        rotatedW * scaleX,
                        rotatedH * scaleY,
                    ),
                )
            }

        val encoded =
            smallEnough(spec) { quality ->
                UIImageJPEGRepresentation(finalImage, quality / 100.0)?.toByteArray()
            } ?: return@withContext AppResult.failure(AppError.Unknown(IllegalStateException("Photo exceeds maximum upload size")))

        val outPath = "${workDir()}/${NSUUID().UUIDString}.jpg"
        encoded.toNsData().writeToFile(outPath, atomically = true)
        val picked =
            PickedMedia(
                uri = NSURL.fileURLWithPath(outPath).absoluteString ?: outPath,
                kind = MediaKind.Image,
                mimeType = "image/jpeg",
                width = outW,
                height = outH,
                sizeBytes = encoded.size.toLong(),
            )
        AppResult.success(PreparedPhoto(bytes = encoded, width = outW, height = outH, media = picked))
    }

    override suspend fun keep(
        bytes: ByteArray,
        mimeType: String,
    ): PickedMedia? = withContext(Dispatchers.Default) {
        if (bytes.isEmpty()) return@withContext null
        val fileName = safeFileName(NSUUID().UUIDString, mimeType)
        val outPath = "${workDir()}/$fileName"
        if (!bytes.toNsData().writeToFile(outPath, atomically = true)) return@withContext null
        describe(NSURL.fileURLWithPath(outPath).absoluteString ?: outPath)
    }

    override fun newCameraFile(): CameraFile {
        val outPath = "${workDir()}/${NSUUID().UUIDString}.jpg"
        return CameraFile(uri = NSURL.fileURLWithPath(outPath).absoluteString ?: outPath)
    }

    override suspend fun copyVideoToTemp(uri: String): String? = withContext(Dispatchers.Default) {
        val src = pathOf(uri)
        val fm = NSFileManager.defaultManager
        if (!fm.fileExistsAtPath(src)) return@withContext null
        val ext = if (src.lowercase().endsWith(".mov")) "mov" else "mp4"
        val dst = "${workDir()}/onvo-video-${NSUUID().UUIDString}.$ext"
        if (fm.copyItemAtPath(src, toPath = dst, error = null)) dst else src
    }

    override suspend fun deleteFile(path: String) = withContext(Dispatchers.Default) {
        NSFileManager.defaultManager.removeItemAtPath(path, error = null)
        Unit
    }

    override suspend fun clean() = withContext(Dispatchers.Default) {
        val dir = "${NSTemporaryDirectory().trimEnd('/')}/onvo-media"
        NSFileManager.defaultManager.removeItemAtPath(dir, error = null)
        Unit
    }
}

private class IosMediaExporter : MediaExporter {
    override suspend fun saveToGallery(
        bytes: ByteArray,
        name: String,
        mimeType: String,
    ): SaveResult {
        if (bytes.isEmpty()) return SaveResult.Failed
        val image = UIImage.imageWithData(bytes.toNsData()) ?: return SaveResult.Failed
        val status =
            suspendCancellableCoroutine { cont ->
                PHPhotoLibrary.requestAuthorizationForAccessLevel(PHAccessLevelAddOnly) { s ->
                    if (cont.isActive) cont.resume(s)
                }
            }
        if (status == PHAuthorizationStatusDenied || status == PHAuthorizationStatusRestricted) return SaveResult.Denied
        if (status != PHAuthorizationStatusAuthorized && status != PHAuthorizationStatusLimited) return SaveResult.Failed
        val ok =
            suspendCancellableCoroutine { cont ->
                PHPhotoLibrary.sharedPhotoLibrary().performChanges(
                    { PHAssetChangeRequest.creationRequestForAssetFromImage(image) },
                    completionHandler = { success, _ -> if (cont.isActive) cont.resume(success) },
                )
            }
        return if (ok) SaveResult.Saved else SaveResult.Failed
    }

    override suspend fun share(
        bytes: ByteArray,
        name: String,
        mimeType: String,
        text: String?,
    ): Boolean = withContext(Dispatchers.Main) {
        val presenter = topMostViewController() ?: return@withContext false
        val outPath = "${NSTemporaryDirectory().trimEnd('/')}/${safeFileName(name, mimeType)}"
        bytes.toNsData().writeToFile(outPath, atomically = true)
        val items = mutableListOf<Any>(NSURL.fileURLWithPath(outPath))
        if (!text.isNullOrBlank()) items.add(text)
        val vc = UIActivityViewController(activityItems = items, applicationActivities = null)
        presenter.presentViewController(vc, animated = true, completion = null)
        true
    }

    override fun openAppSettings() {
        val url = NSURL.URLWithString(UIApplicationOpenSettingsURLString) ?: return
        UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any>(), completionHandler = null)
    }
}

private fun ByteArray.toNsData(): NSData = memScoped {
    NSData.create(bytes = allocArrayOf(this@toNsData), length = size.toULong())
}

private fun NSData.toByteArray(): ByteArray {
    val len = length.toInt()
    if (len <= 0) return ByteArray(0)
    val out = ByteArray(len)
    out.usePinned { pinned -> memcpy(pinned.addressOf(0), bytes, length) }
    return out
}

internal actual fun createMediaFiles(): MediaFiles = IosMediaFiles()

internal actual fun createMediaExporter(): MediaExporter = IosMediaExporter()
