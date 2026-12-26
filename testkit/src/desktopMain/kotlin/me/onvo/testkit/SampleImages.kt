package me.onvo.testkit

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.Uri
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import java.io.File
import kotlinx.coroutines.Dispatchers
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode

/**
 * Pictures without a network. An address gets, in this order: the sample packed with this module,
 * the file of the same path in the web client's `public` folder, or a calm picture made from
 * the address, which is the same in every run.
 */
object SampleImages {
    private val web: File? =
        generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "apps/web/public") }
            .find(File::isDirectory)

    /** Makes this the image loader of the process. */
    fun install() {
        SingletonImageLoader.setUnsafe(
            ImageLoader
                .Builder(PlatformContext.INSTANCE)
                .components { add(Fetcher.Factory<Uri> { uri, _, _ -> SampleFetcher(uri).takeIf { uri.scheme in remote } }) }
                .interceptorCoroutineContext(Dispatchers.Unconfined)
                .fetcherCoroutineContext(Dispatchers.Unconfined)
                .decoderCoroutineContext(Dispatchers.Unconfined)
                .diskCache(null)
                .build(),
        )
    }

    /** The picture behind an address. */
    fun bitmap(url: String): Bitmap {
        val path =
            url
                .substringAfter("://")
                .substringAfter('/', "")
                .substringBefore('?')
                .substringBefore('#')
        val isIcon = path.startsWith("icons/")
        val packed = SampleImages::class.java.getResourceAsStream("/samples/${path.replaceFirst("icons/", "covers/")}")
        val bytes = packed?.use { it.readBytes() } ?: web?.let { File(it, path) }?.takeIf { it.isFile && ".." !in path }?.readBytes()
        val image = bytes?.let { runCatching { Image.makeFromEncoded(it) }.getOrNull() } ?: return calm(url)
        return if (isIcon) image.square() else Bitmap.makeFromImage(image)
    }

    private fun Image.square(): Bitmap {
        val side = minOf(width, height).toFloat()
        val bitmap = Bitmap().apply { allocN32Pixels(side.toInt(), side.toInt()) }
        val from = Rect.makeXYWH((width - side) / 2, (height - side) / 2, side, side)
        Canvas(bitmap).drawImageRect(this, from, Rect.makeWH(side, side), SamplingMode.LINEAR, null, true)
        return bitmap.setImmutable()
    }

    /** Two quiet neighbours on the color wheel, from corner to corner. */
    private fun calm(url: String): Bitmap {
        val seed = url.hashCode()
        val hue = (seed and 0xFFFF) % 360 / 360f
        val from = java.awt.Color.HSBtoRGB(hue, 0.42f, 0.62f)
        val to = java.awt.Color.HSBtoRGB(hue + 0.09f, 0.55f, 0.30f)
        val fromR = (from ushr 16) and 0xFF
        val fromG = (from ushr 8) and 0xFF
        val fromB = from and 0xFF
        val toR = (to ushr 16) and 0xFF
        val toG = (to ushr 8) and 0xFF
        val toB = to and 0xFF
        val bytes = ByteArray(CALM * CALM * 4)
        val span = (2 * (CALM - 1)).toFloat()
        var idx = 0
        for (y in 0 until CALM) {
            for (x in 0 until CALM) {
                val t = (x + y) / span
                bytes[idx++] = (fromB + ((toB - fromB) * t).toInt()).toByte()
                bytes[idx++] = (fromG + ((toG - fromG) * t).toInt()).toByte()
                bytes[idx++] = (fromR + ((toR - fromR) * t).toInt()).toByte()
                bytes[idx++] = 0xFF.toByte()
            }
        }
        val bitmap = Bitmap().apply {
            allocN32Pixels(CALM, CALM)
            installPixels(imageInfo, bytes, CALM * 4)
        }
        return bitmap.setImmutable()
    }

    private val remote = setOf("http", "https")
    private const val CALM = 320
}

private class SampleFetcher(
    private val uri: Uri,
) : Fetcher {
    override suspend fun fetch(): FetchResult =
        ImageFetchResult(SampleImages.bitmap(uri.toString()).asImage(), isSampled = false, DataSource.MEMORY)
}
