package me.onvo.ui.feature.stories

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.onvo.platform.storage.LocalFileReader
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface

internal actual suspend fun decodeStoryImageBitmap(localPath: String): ImageBitmap? =
    withContext(Dispatchers.IO) {
        runCatching {
            val bytes = LocalFileReader().readBytes(localPath) ?: return@runCatching null
            if (bytes.isEmpty()) return@runCatching null
            val image = Image.makeFromEncoded(bytes)
            try {
                image.toComposeImageBitmap()
            } finally {
                image.close()
            }
        }.getOrNull()
    }

internal actual suspend fun writeCroppedStoryJpeg(bitmap: ImageBitmap): String? =
    withContext(Dispatchers.IO) {
        runCatching {
            val image = Image.makeFromBitmap(bitmap.asSkiaBitmap())
            val encoded = try {
                val (targetW, targetH) = storyTargetPixels(image.width, image.height, maxEdge = 1440)
                if (targetW != image.width || targetH != image.height) {
                    val surface = Surface.makeRasterN32Premul(targetW, targetH)
                    try {
                        surface.canvas.drawImageRect(image, Rect.makeWH(targetW.toFloat(), targetH.toFloat()))
                        val snap = surface.makeImageSnapshot()
                        try {
                            snap.encodeToData(EncodedImageFormat.JPEG, 85)?.bytes
                        } finally {
                            snap.close()
                        }
                    } finally {
                        surface.close()
                    }
                } else {
                    image.encodeToData(EncodedImageFormat.JPEG, 85)?.bytes
                }
            } finally {
                image.close()
            } ?: return@runCatching null
            val file = File.createTempFile("onvo-story-", ".jpg")
            file.writeBytes(encoded)
            file.absolutePath
        }.getOrNull()
    }
