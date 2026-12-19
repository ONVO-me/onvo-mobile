package me.onvo.domain.feature.media

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pixel-space downscale budget and JPEG encoding quality per upload category.
 *
 * Dimensions are in physical pixels rather than UI points (fixing iOS bug #1 where
 * point-based scaling produced ~3x oversized uploads on 3x displays). Replies share
 * [Message]'s budget while requesting the `reply_media` permit kind on the wire.
 */
enum class UploadPurpose(
    val maxPixels: Int,
    val jpegQuality: Float,
) {
    Avatar(512, 0.85f),
    Story(1440, 0.85f),
    Message(1280, 0.72f),
}

/**
 * Computes the target physical pixel dimensions `(width, height)` for downscaling a
 * [srcW] x [srcH] image so its longest edge is at most [maxPixels].
 *
 * - Never upscales: returns `srcW to srcH` unchanged when `max(srcW, srcH) <= maxPixels`.
 * - Preserves aspect ratio via rounded proportional scaling.
 * - Guarantees each output dimension is at least `1` pixel.
 */
fun targetPixelSize(
    srcW: Int,
    srcH: Int,
    maxPixels: Int,
): Pair<Int, Int> {
    require(srcW > 0) { "srcW must be positive, was $srcW" }
    require(srcH > 0) { "srcH must be positive, was $srcH" }
    require(maxPixels > 0) { "maxPixels must be positive, was $maxPixels" }

    val longest = max(srcW, srcH)
    if (longest <= maxPixels) return srcW to srcH

    val scale = maxPixels.toDouble() / longest.toDouble()
    val dstW = min(maxPixels, max(1, (srcW * scale).roundToInt()))
    val dstH = min(maxPixels, max(1, (srcH * scale).roundToInt()))
    return dstW to dstH
}
