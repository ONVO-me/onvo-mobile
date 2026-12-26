package me.onvo.platform.picture

import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

actual fun pictureEncoder(): PictureEncoder = DesktopPictureEncoder

private object DesktopPictureEncoder : PictureEncoder {
    override suspend fun jpeg(
        picture: ByteArray,
        maxPixels: Int,
        maxBytes: Int,
    ): ByteArray? = withContext(Dispatchers.Default) {
        val source = read(picture) ?: return@withContext null
        val ratio = minOf(1.0, maxPixels.toDouble() / maxOf(source.width, source.height))
        val width = (source.width * ratio).roundToInt().coerceAtLeast(1)
        val height = (source.height * ratio).roundToInt().coerceAtLeast(1)
        val drawn = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        drawn.createGraphics().apply {
            color = Color.WHITE
            fillRect(0, 0, width, height)
            setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            drawImage(source, 0, 0, width, height, null)
            dispose()
        }
        JPEG_QUALITIES.firstNotNullOfOrNull { quality -> encode(drawn, quality / 100f).takeIf { it.size <= maxBytes } }
    }

    private fun read(picture: ByteArray): BufferedImage? = try {
        ImageIO.read(ByteArrayInputStream(picture))
    } catch (_: IOException) {
        null
    }

    private fun encode(
        image: BufferedImage,
        quality: Float,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        ImageIO.createImageOutputStream(out).use { stream ->
            writer.output = stream
            val settings =
                writer.defaultWriteParam.apply {
                    compressionMode = ImageWriteParam.MODE_EXPLICIT
                    compressionQuality = quality
                }
            writer.write(null, IIOImage(image, null, null), settings)
        }
        writer.dispose()
        return out.toByteArray()
    }
}
