@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package me.onvo.platform.picture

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
import platform.UIKit.UIColor
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsImageRendererFormat
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.posix.memcpy

private class IosPictureEncoder : PictureEncoder {
    override suspend fun jpeg(
        picture: ByteArray,
        maxPixels: Int,
        maxBytes: Int,
    ): ByteArray? = withContext(Dispatchers.Default) {
        if (picture.isEmpty() || maxPixels <= 0 || maxBytes <= 0) return@withContext null
        val nsData = memScoped { NSData.create(bytes = allocArrayOf(picture), length = picture.size.toULong()) }
        val source = UIImage.imageWithData(nsData) ?: return@withContext null
        val (srcW, srcH) =
            source.size.useContents {
                (width * source.scale).roundToInt() to (height * source.scale).roundToInt()
            }
        if (srcW <= 0 || srcH <= 0) return@withContext null
        val scale = minOf(1.0, maxPixels.toDouble() / maxOf(srcW, srcH, 1))
        val targetW = maxOf(1, (srcW * scale).roundToInt())
        val targetH = maxOf(1, (srcH * scale).roundToInt())

        val format =
            UIGraphicsImageRendererFormat.defaultFormat().apply {
                this.scale = 1.0
                this.opaque = true
            }
        val rendered =
            UIGraphicsImageRenderer(size = CGSizeMake(targetW.toDouble(), targetH.toDouble()), format = format).imageWithActions { ctx ->
                UIColor.whiteColor.setFill()
                ctx?.fillRect(CGRectMake(0.0, 0.0, targetW.toDouble(), targetH.toDouble()))
                source.drawInRect(CGRectMake(0.0, 0.0, targetW.toDouble(), targetH.toDouble()))
            }

        for (quality in JPEG_QUALITIES) {
            val encoded = UIImageJPEGRepresentation(rendered, quality / 100.0)?.toByteArray() ?: continue
            if (encoded.size <= maxBytes) return@withContext encoded
        }
        null
    }
}

private fun NSData.toByteArray(): ByteArray {
    val len = length.toInt()
    if (len <= 0) return ByteArray(0)
    val out = ByteArray(len)
    out.usePinned { pinned -> memcpy(pinned.addressOf(0), bytes, length) }
    return out
}

actual fun pictureEncoder(): PictureEncoder = IosPictureEncoder()
