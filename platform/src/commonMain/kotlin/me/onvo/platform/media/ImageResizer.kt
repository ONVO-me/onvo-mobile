package me.onvo.platform.media

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pixel-accurate image downscaler + JPEG encoder.
 *
 * Fixes the iOS `MediaUploader` points-vs-pixels bug where `UIGraphicsImageRenderer` defaulted to
 * screen scale (`@3x`), scaling 1280-point images up to ~3840 px.
 *
 * Upload presets (see `UploadPurpose` in `:domain`):
 * - Avatar: `maxPixels = 512`, `quality = 0.85f`
 * - Story: `maxPixels = 1440`, `quality = 0.85f`
 * - Message / Post / Reply: `maxPixels = 1280`, `quality = 0.72f`
 */
interface ImageResizer {
    /**
     * Decodes [bytes], scales down so the longest edge is at most [maxPixels] (never upscaling),
     * and encodes as JPEG with compression [quality] in `(0f, 1f]`. Returns `null` if [bytes]
     * cannot be decoded.
     */
    suspend fun resizeToJpeg(
        bytes: ByteArray,
        maxPixels: Int,
        quality: Float = 0.85f,
    ): ByteArray?
}

/**
 * Pure pixel-dimension calculator: longest edge <= [maxPixels], never upscales, preserves aspect
 * ratio, minimum 1x1. Returns `(0, 0)` for non-positive inputs.
 */
fun computeScaledPixelDimensions(
    srcWidth: Int,
    srcHeight: Int,
    maxPixels: Int,
): Pair<Int, Int> {
    if (srcWidth <= 0 || srcHeight <= 0 || maxPixels <= 0) return 0 to 0
    val longest = max(srcWidth, srcHeight)
    if (longest <= maxPixels) return srcWidth to srcHeight
    val scale = min(1.0, maxPixels.toDouble() / longest.toDouble())
    val targetW = max(1, (srcWidth * scale).roundToInt())
    val targetH = max(1, (srcHeight * scale).roundToInt())
    return targetW to targetH
}

expect class ImageResizerFactory() {
    fun create(): ImageResizer
}
