package me.onvo.domain.feature.media

/**
 * Platform image downscaler and JPEG encoder.
 *
 * Implementations in `:platform` decode [bytes], compute pixel dimensions using
 * [targetPixelSize] so the longest edge is at most [maxPixels] physical pixels (never
 * upscaling, always at 1x pixel scale), and encode the result as JPEG at [quality] (`0f..1f`).
 */
fun interface ImageDownscaler {
    suspend fun downscaleToJpeg(
        bytes: ByteArray,
        maxPixels: Int,
        quality: Float,
    ): ByteArray

    companion object {
        /** Default pass-through used until `:platform` binds a real pixel-accurate encoder in DI. */
        val PassThrough: ImageDownscaler = ImageDownscaler { bytes, _, _ -> bytes }
    }
}
