package me.onvo.platform.picture

/**
 * Makes pictures small enough to send. The result is a new file: place, camera and everything else
 * that a phone writes into a photo stay behind.
 */
interface PictureEncoder {
    /**
     * An upright JPEG with a white background, at most [maxPixels] on its longest side.
     *
     * @param picture JPEG, PNG, WebP, GIF, and HEIF where the system can read it.
     * @return null when it can not be read, or does not fit into [maxBytes] even at a low quality.
     */
    suspend fun jpeg(
        picture: ByteArray,
        maxPixels: Int,
        maxBytes: Int,
    ): ByteArray?
}

expect fun pictureEncoder(): PictureEncoder

/** From good to just acceptable. */
internal val JPEG_QUALITIES = listOf(85, 70, 55, 40)
