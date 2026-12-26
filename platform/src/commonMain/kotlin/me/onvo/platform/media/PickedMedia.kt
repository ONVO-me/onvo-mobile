package me.onvo.platform.media

enum class MediaKind { Image, Video }

/** What a picker offers. */
enum class PickTypes { Images, Videos, ImagesAndVideos }

/**
 * A photo or a video that a person picked, took or drew. It is an address, never the pixels: a modern
 * camera makes pictures of 48 megapixels, which would take 190 MB of memory.
 *
 * @property uri a `content:` or `file:` address. The app may read it until it is closed.
 * @property width in pixels, the way the picture is meant to be seen. 0 when unknown.
 * @property height see [width].
 * @property sizeBytes null when the provider does not tell.
 */
data class PickedMedia(
    val uri: String,
    val kind: MediaKind,
    val mimeType: String,
    val width: Int = 0,
    val height: Int = 0,
    val sizeBytes: Long? = null,
    val durationMillis: Long? = null,
) {
    /** Width divided by height, or null when the size is unknown. */
    val aspect: Float? get() = if (width > 0 && height > 0) width.toFloat() / height else null
}

/** A part of a picture in shares of its size, from 0 to 1, as it is seen after [quarterTurns] to the left. */
data class PhotoCrop(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val quarterTurns: Int = 0,
) {
    companion object {
        val Whole = PhotoCrop(0f, 0f, 1f, 1f)
    }
}

/**
 * What an upload may be. The server refuses larger files and makes its own crops, so a picture is
 * never sent larger than the largest crop needs.
 *
 * @property maxPixels the longest side of the result.
 */
data class PhotoSpec(
    val maxPixels: Int,
    val maxBytes: Int,
    val quality: Int = 85,
) {
    companion object {
        val Avatar = PhotoSpec(maxPixels = 1024, maxBytes = 2 shl 20)
        val Message = PhotoSpec(maxPixels = 1600, maxBytes = 3 shl 20)
        val Post = Message
        val Header = PhotoSpec(maxPixels = 1920, maxBytes = 6 shl 20)
        val Story = Header
        val GameImage = Header
    }
}

/** A JPEG that is ready to be sent. It holds no location, no camera data and no transparency. */
class PreparedPhoto(
    val bytes: ByteArray,
    val width: Int,
    val height: Int,
    /** The same picture as a file, for previews and for another crop. */
    val media: PickedMedia,
) {
    val mimeType: String get() = "image/jpeg"
    val fileName: String get() = "upload.jpg"
}

/** The size of a picture after it was cropped and scaled down. */
internal fun fittedSize(
    width: Int,
    height: Int,
    maxPixels: Int,
): Pair<Int, Int> {
    val scale = minOf(1.0, maxPixels.toDouble() / maxOf(width, height, 1))
    return maxOf(1, kotlin.math.round(width * scale).toInt()) to maxOf(1, kotlin.math.round(height * scale).toInt())
}

/** How many times a picture can be halved while it is read and still be at least [needed] pixels long. */
internal fun sampleSize(
    longestSide: Int,
    needed: Int,
): Int {
    var sample = 1
    while (longestSide / (sample * 2) >= needed) sample *= 2
    return sample
}

/** Pixels of a crop inside a picture of this size. It never leaves the picture and is never empty. */
internal fun PhotoCrop.pixels(
    width: Int,
    height: Int,
): IntArray {
    val x = (left * width).toInt().coerceIn(0, width - 1)
    val y = (top * height).toInt().coerceIn(0, height - 1)
    val w =
        kotlin.math
            .round(this.width * width)
            .toInt()
            .coerceIn(1, width - x)
    val h =
        kotlin.math
            .round(this.height * height)
            .toInt()
            .coerceIn(1, height - y)
    return intArrayOf(x, y, w, h)
}

/** Tries lower qualities until the file is small enough. Null when it never is. */
internal inline fun smallEnough(
    spec: PhotoSpec,
    encode: (quality: Int) -> ByteArray?,
): ByteArray? {
    var quality = spec.quality
    while (quality >= 40) {
        val bytes = encode(quality) ?: return null
        if (bytes.size <= spec.maxBytes) return bytes
        quality -= 15
    }
    return null
}
