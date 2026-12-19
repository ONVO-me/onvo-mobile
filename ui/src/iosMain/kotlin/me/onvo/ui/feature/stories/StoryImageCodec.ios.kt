package me.onvo.ui.feature.stories

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArrayOf
import kotlinx.cinterop.memScoped
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.onvo.platform.storage.LocalFileReader
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import platform.Foundation.NSData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.Foundation.create
import platform.Foundation.writeToFile

internal actual suspend fun decodeStoryImageBitmap(localPath: String): ImageBitmap? =
    withContext(Dispatchers.Default) {
        runCatching {
            val bytes = LocalFileReader().readBytes(localPath) ?: return@runCatching null
            if (bytes.isEmpty()) return@runCatching null
            Image.makeFromEncoded(bytes).use { image ->
                image.toComposeImageBitmap()
            }
        }.getOrNull()
    }

@OptIn(ExperimentalForeignApi::class)
internal actual suspend fun writeCroppedStoryJpeg(bitmap: ImageBitmap): String? =
    withContext(Dispatchers.Default) {
        runCatching {
            val encoded = Image.makeFromBitmap(bitmap.asSkiaBitmap()).use { image ->
                val (targetW, targetH) = storyTargetPixels(image.width, image.height, maxEdge = 1440)
                if (targetW != image.width || targetH != image.height) {
                    Surface.makeRasterN32Premul(targetW, targetH).use { surface ->
                        surface.canvas.drawImageRect(image, Rect.makeWH(targetW.toFloat(), targetH.toFloat()))
                        surface.makeImageSnapshot().use { snap ->
                            snap.encodeToData(EncodedImageFormat.JPEG, 85)?.bytes
                        }
                    }
                } else {
                    image.encodeToData(EncodedImageFormat.JPEG, 85)?.bytes
                }
            } ?: return@runCatching null
            if (encoded.isEmpty()) return@runCatching null
            val path = "${NSTemporaryDirectory()}onvo-story-${NSUUID().UUIDString}.jpg"
            val data = memScoped {
                NSData.create(bytes = allocArrayOf(encoded), length = encoded.size.toULong())
            }
            if (data.writeToFile(path, atomically = true)) path else null
        }.getOrNull()
    }
