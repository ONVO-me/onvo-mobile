package me.onvo.ui.feature.media

import kotlin.coroutines.resume
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArrayOf
import kotlinx.cinterop.memScoped
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import me.onvo.platform.storage.LocalFileReader
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import platform.Foundation.NSData
import platform.Foundation.create
import platform.Photos.PHAssetChangeRequest
import platform.Photos.PHPhotoLibrary
import platform.UIKit.UIImage

actual suspend fun preparePostPhoto(localPath: String): ByteArray =
    withContext(Dispatchers.Default) {
        val bytes = checkNotNull(LocalFileReader().readBytes(localPath))
        require(bytes.size in 1..10 * 1024 * 1024)
        val image = Image.makeFromEncoded(bytes)
        try {
            var limit = 1600
            repeat(10) {
                ensureActive()
                val (width, height) = photoDimensions(image.width, image.height, limit)
                val surface = Surface.makeRasterN32Premul(width, height)
                val png =
                    try {
                        surface.canvas.drawImageRect(image, Rect.makeWH(width.toFloat(), height.toFloat()))
                        val snapshot = surface.makeImageSnapshot()
                        try {
                            snapshot.encodeToData(EncodedImageFormat.PNG)?.bytes
                        } finally {
                            snapshot.close()
                        }
                    } finally {
                        surface.close()
                    }
                if (png != null && png.size <= 3 * 1024 * 1024) return@withContext png
                limit = (limit * .75).toInt().coerceAtLeast(64)
            }
        } finally {
            image.close()
        }
        error("Photo could not be prepared")
    }

@OptIn(ExperimentalForeignApi::class)
internal actual suspend fun saveMessageImage(
    bytes: ByteArray,
    mimeType: String,
    filename: String,
    isCurrent: () -> Boolean,
): Boolean {
    if (!isCurrent()) return false
    val data = memScoped { NSData.create(bytes = allocArrayOf(bytes), length = bytes.size.toULong()) }
    val image = UIImage.imageWithData(data) ?: return false
    return suspendCancellableCoroutine { continuation ->
        PHPhotoLibrary.sharedPhotoLibrary().performChanges(
            {
                if (isCurrent()) PHAssetChangeRequest.creationRequestForAssetFromImage(image)
            },
            completionHandler = { success, _ ->
                if (continuation.isActive) continuation.resume(success && isCurrent())
            },
        )
    }
}
