package me.onvo.design.media

import coil3.PlatformContext
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import kotlin.io.encoding.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.Buffer

/** The original of a picture, for the share sheet and the gallery. */
internal class PictureFile(
    val bytes: ByteArray,
    val mimeType: String,
)

/**
 * Loads the largest stored size. The CDN keeps pictures as WebP, which many apps do not open, so
 * those become a JPEG, or a PNG when the picture is see-through. Null when it cannot be loaded.
 */
internal suspend fun loadPictureFile(
    context: PlatformContext,
    url: String,
): PictureFile? {
    val address = MediaUrl.resolve(url) ?: return null
    // Uploads of long ago lack the largest size.
    for (source in listOf(MediaUrl.identity(address), address).distinct()) {
        val original = originalBytes(context, source)
        val type = original?.let(::pictureType)
        if (original != null && type != null && type != "image/webp") return PictureFile(original, type)

        val request =
            ImageRequest
                .Builder(context)
                .data(source)
                .size(ImageTarget.DETAIL_PIXELS)
                .still()
                .readable()
                .memoryCachePolicy(CachePolicy.DISABLED)
                .build()
        val image = (OnvoImages.loader(context).execute(request) as? SuccessResult)?.image ?: continue
        return withContext(Dispatchers.Default) { image.encoded() }
    }
    return null
}

/** The file from the disk cache, where loading it puts it. */
private suspend fun originalBytes(
    context: PlatformContext,
    url: String,
): ByteArray? {
    if (url.startsWith("data:", ignoreCase = true)) {
        val data = url.substringAfter(";base64,", "").ifEmpty { return null }
        return try {
            Base64.Mime.decode(data)
        } catch (_: IllegalArgumentException) {
            null
        }
    }
    val loader = OnvoImages.loader(context)
    val request =
        ImageRequest
            .Builder(context)
            .data(url)
            .size(PEEK_PIXELS)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .build()
    if (loader.execute(request) !is SuccessResult) return null
    return withContext(Dispatchers.Default) {
        val cache = loader.diskCache ?: return@withContext null
        cache.openSnapshot(url)?.use { snapshot ->
            Buffer().also { buffer -> cache.fileSystem.read(snapshot.data) { readAll(buffer) } }.readByteArray()
        }
    }
}

/** Reads the first bytes. The ending of an address says nothing about what is behind it. */
internal fun pictureType(bytes: ByteArray): String? {
    fun has(
        text: String,
        at: Int,
    ) = bytes.size >= at + text.length && text.indices.all { bytes[at + it].toInt().and(0xFF) == text[it].code }
    return when {
        has("\u00FF\u00D8\u00FF", 0) -> "image/jpeg"
        has("\u0089PNG", 0) -> "image/png"
        has("GIF8", 0) -> "image/gif"
        has("RIFF", 0) && has("WEBP", 8) -> "image/webp"
        else -> null
    }
}

private const val PEEK_PIXELS = 64

/** A JPEG, or a PNG when parts of the picture are see-through. */
internal expect fun coil3.Image.encoded(): PictureFile?
