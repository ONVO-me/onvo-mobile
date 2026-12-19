@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package me.onvo.platform.media

import kotlin.math.roundToInt
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.allocArrayOf
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.Foundation.create
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsImageRendererFormat
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.posix.memcpy

/**
 * Pixel-accurate iOS image downscaler.
 *
 * Uses `UIGraphicsImageRendererFormat.defaultFormat()` with `scale = 1.0` so the rendered output
 * has exact pixel dimensions `(targetW, targetH)` rather than multiplying by screen scale (`@3x`).
 */
class IosImageResizer : ImageResizer {
    override suspend fun resizeToJpeg(
        bytes: ByteArray,
        maxPixels: Int,
        quality: Float,
    ): ByteArray? = withContext(Dispatchers.Default) {
        if (bytes.isEmpty() || maxPixels <= 0) return@withContext null
        val nsData =
            memScoped {
                NSData.create(bytes = allocArrayOf(bytes), length = bytes.size.toULong())
            }
        val image = UIImage.imageWithData(nsData) ?: return@withContext null
        val (srcW, srcH) =
            image.size.useContents {
                (width * image.scale).roundToInt() to (height * image.scale).roundToInt()
            }
        val (targetW, targetH) = computeScaledPixelDimensions(srcW, srcH, maxPixels)
        if (targetW <= 0 || targetH <= 0) return@withContext null

        val format =
            UIGraphicsImageRendererFormat.defaultFormat().apply {
                scale = 1.0
                opaque = true
            }
        val renderer =
            UIGraphicsImageRenderer(
                size = CGSizeMake(targetW.toDouble(), targetH.toDouble()),
                format = format,
            )
        val rendered =
            renderer.imageWithActions { _ ->
                image.drawInRect(CGRectMake(0.0, 0.0, targetW.toDouble(), targetH.toDouble()))
            }
        val clampedQuality = quality.toDouble().coerceIn(0.1, 1.0)
        val jpegData = UIImageJPEGRepresentation(rendered, clampedQuality) ?: return@withContext null
        jpegData.toByteArray()
    }
}

private fun NSData.toByteArray(): ByteArray {
    val len = length.toInt()
    if (len <= 0) return ByteArray(0)
    val out = ByteArray(len)
    out.usePinned { pinned ->
        memcpy(pinned.addressOf(0), bytes, length)
    }
    return out
}

actual class ImageResizerFactory {
    actual fun create(): ImageResizer = IosImageResizer()
}
