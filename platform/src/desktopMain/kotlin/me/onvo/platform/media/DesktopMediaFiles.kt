package me.onvo.platform.media

import java.awt.Color
import java.awt.Desktop
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.URISyntaxException
import java.nio.file.Files
import java.util.UUID
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import javax.imageio.stream.MemoryCacheImageOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult

internal actual fun createMediaFiles(): MediaFiles = DesktopMediaFiles()

internal actual fun createMediaExporter(): MediaExporter = DesktopMediaExporter()

/** The desktop reads the formats that Java knows: JPEG, PNG, GIF and BMP. */
internal class DesktopMediaFiles : MediaFiles {
    private val folder = File(System.getProperty("java.io.tmpdir"), "onvo-picks")

    override suspend fun describe(uri: String): PickedMedia? = withContext(Dispatchers.IO) {
        val file = fileOf(uri)?.takeIf { it.isFile } ?: return@withContext null
        val mime = Files.probeContentType(file.toPath()) ?: return@withContext null
        when {
            mime.startsWith("video/") -> PickedMedia(uri, MediaKind.Video, mime, sizeBytes = file.length())
            mime.startsWith("image/") ->
                size(file)?.let { (width, height) ->
                    PickedMedia(uri, MediaKind.Image, mime, width, height, file.length())
                }
            else -> null
        }
    }

    override suspend fun read(
        media: PickedMedia,
        onChunk: suspend (bytes: ByteArray, count: Int) -> Unit,
    ): AppResult<Unit, AppError> = withContext(Dispatchers.IO) {
        val file = fileOf(media.uri) ?: return@withContext AppResult.failure(AppError.Local.NotFound())
        try {
            file.inputStream().use {
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = it.read(buffer)
                    if (count < 0) break
                    if (count > 0) onChunk(buffer, count)
                }
            }
            AppResult.success(Unit)
        } catch (error: IOException) {
            AppResult.failure(AppError.Local.Unknown(error))
        }
    }

    override suspend fun preparePhoto(
        media: PickedMedia,
        spec: PhotoSpec,
        crop: PhotoCrop,
    ): AppResult<PreparedPhoto, AppError> = withContext(Dispatchers.IO) {
        try {
            val stored =
                fileOf(media.uri)?.let { ImageIO.read(it) }
                    ?: return@withContext AppResult.failure(AppError.Local.CorruptedData())
            val seen = turned(stored, crop.quarterTurns)
            val part = crop.pixels(seen.width, seen.height)
            val (width, height) = fittedSize(part[2], part[3], spec.maxPixels)
            val result = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
            result.createGraphics().apply {
                color = Color.WHITE
                fillRect(0, 0, width, height)
                setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
                drawImage(seen, 0, 0, width, height, part[0], part[1], part[0] + part[2], part[1] + part[3], null)
                dispose()
            }
            val bytes =
                smallEnough(spec) { jpeg(result, it) }
                    ?: return@withContext AppResult.failure(AppError.Local.CorruptedData())
            val file = keep(bytes, "image/jpeg") ?: return@withContext AppResult.failure(AppError.Local.DiskFull())
            AppResult.success(PreparedPhoto(bytes, width, height, file))
        } catch (error: IOException) {
            AppResult.failure(AppError.Local.Unknown(error))
        }
    }

    override suspend fun keep(
        bytes: ByteArray,
        mimeType: String,
    ): PickedMedia? = withContext(Dispatchers.IO) {
        try {
            folder.mkdirs()
            val file = File(folder, safeFileName(UUID.randomUUID().toString(), mimeType))
            file.writeBytes(bytes)
            val (width, height) = size(file) ?: (0 to 0)
            val kind = if (mimeType.startsWith("video/")) MediaKind.Video else MediaKind.Image
            PickedMedia(file.toURI().toString(), kind, mimeType, width, height, file.length())
        } catch (_: IOException) {
            null
        }
    }

    override fun newCameraFile(): CameraFile? = null

    override suspend fun copyVideoToTemp(uri: String): String? = withContext(Dispatchers.IO) {
        val src = fileOf(uri)?.takeIf { it.isFile } ?: return@withContext null
        folder.mkdirs()
        val ext = src.extension.ifEmpty { "mp4" }
        val dst = File(folder, "onvo-video-${UUID.randomUUID()}.$ext")
        src.copyTo(dst, overwrite = true)
        dst.absolutePath
    }

    override suspend fun deleteFile(path: String) {
        withContext(Dispatchers.IO) { File(path).delete() }
    }

    override suspend fun clean() {
        withContext(Dispatchers.IO) { folder.listFiles()?.forEach { it.delete() } }
    }

    private fun fileOf(uri: String): File? = try {
        if (uri.startsWith("file:")) File(URI(uri)) else null
    } catch (_: URISyntaxException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun size(file: File): Pair<Int, Int>? = ImageIO.createImageInputStream(file)?.use { stream ->
        val reader = ImageIO.getImageReaders(stream).asSequence().firstOrNull() ?: return null
        try {
            reader.input = stream
            reader.getWidth(0) to reader.getHeight(0)
        } finally {
            reader.dispose()
        }
    }

    private fun turned(
        image: BufferedImage,
        left: Int,
    ): BufferedImage {
        val turns = (left % 4 + 4) % 4
        if (turns == 0) return image
        val swaps = turns % 2 != 0
        val width = if (swaps) image.height else image.width
        val height = if (swaps) image.width else image.height
        return BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB).also { result ->
            result.createGraphics().apply {
                translate(width / 2.0, height / 2.0)
                rotate(-Math.PI / 2 * turns)
                drawImage(image, -image.width / 2, -image.height / 2, null)
                dispose()
            }
        }
    }

    private fun jpeg(
        image: BufferedImage,
        quality: Int,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        try {
            MemoryCacheImageOutputStream(out).use { stream ->
                writer.output = stream
                val settings =
                    writer.defaultWriteParam.apply {
                        compressionMode = ImageWriteParam.MODE_EXPLICIT
                        compressionQuality = quality / 100f
                    }
                writer.write(null, IIOImage(image, null, null), settings)
            }
        } finally {
            writer.dispose()
        }
        return out.toByteArray()
    }
}

/** The desktop has no gallery and no share sheet: files go to the Downloads folder. */
internal class DesktopMediaExporter : MediaExporter {
    override suspend fun saveToGallery(
        bytes: ByteArray,
        name: String,
        mimeType: String,
    ): SaveResult = if (write(bytes, name, mimeType) != null) SaveResult.Saved else SaveResult.Failed

    override suspend fun share(
        bytes: ByteArray,
        name: String,
        mimeType: String,
        text: String?,
    ): Boolean {
        val file = write(bytes, name, mimeType) ?: return false
        return withContext(Dispatchers.IO) {
            try {
                if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(file.parentFile)
                true
            } catch (_: IOException) {
                false
            } catch (_: UnsupportedOperationException) {
                false
            }
        }
    }

    override fun openAppSettings() = Unit

    private suspend fun write(
        bytes: ByteArray,
        name: String,
        mimeType: String,
    ): File? = withContext(Dispatchers.IO) {
        try {
            val downloads = File(System.getProperty("user.home"), "Downloads").apply { mkdirs() }
            val wanted = File(downloads, safeFileName(name, mimeType))
            val file =
                generateSequence(1) { it + 1 }
                    .map { if (it == 1) wanted else File(downloads, "${wanted.nameWithoutExtension} $it.${wanted.extension}") }
                    .first { !it.exists() }
            file.writeBytes(bytes)
            file
        } catch (_: IOException) {
            null
        }
    }
}
