package me.onvo.platform.media

import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DesktopImageResizer : ImageResizer {
    override suspend fun resizeToJpeg(
        bytes: ByteArray,
        maxPixels: Int,
        quality: Float,
    ): ByteArray? = withContext(Dispatchers.IO) {
        if (bytes.isEmpty() || maxPixels <= 0) return@withContext null
        val src = runCatching { ImageIO.read(ByteArrayInputStream(bytes)) }.getOrNull() ?: return@withContext null
        val (targetW, targetH) = computeScaledPixelDimensions(src.width, src.height, maxPixels)
        if (targetW <= 0 || targetH <= 0) return@withContext null

        val rgb = BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_RGB)
        val g = rgb.createGraphics()
        try {
            g.color = Color.WHITE
            g.fillRect(0, 0, targetW, targetH)
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.drawImage(src, 0, 0, targetW, targetH, null)
        } finally {
            g.dispose()
        }

        val out = ByteArrayOutputStream()
        val writers = ImageIO.getImageWritersByFormatName("jpeg")
        if (!writers.hasNext()) {
            ImageIO.write(rgb, "jpg", out)
            return@withContext out.toByteArray()
        }
        val writer = writers.next()
        try {
            val ios = ImageIO.createImageOutputStream(out)
            writer.output = ios
            val param =
                writer.defaultWriteParam.apply {
                    if (canWriteCompressed()) {
                        compressionMode = ImageWriteParam.MODE_EXPLICIT
                        compressionQuality = quality.coerceIn(0.1f, 1.0f)
                    }
                }
            writer.write(null, IIOImage(rgb, null, null), param)
            ios.flush()
            ios.close()
        } finally {
            writer.dispose()
        }
        out.toByteArray()
    }
}

actual class ImageResizerFactory {
    actual fun create(): ImageResizer = DesktopImageResizer()
}
