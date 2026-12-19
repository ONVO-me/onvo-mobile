package me.onvo.ui.feature.stories

import androidx.compose.ui.graphics.ImageBitmap
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Platform image helpers for [AddStorySheet]: decode a picked gallery image into an [ImageBitmap]
 * for the 9:16 [me.onvo.ui.common.ImageCropper], then encode the cropped bitmap into a temporary
 * JPEG file (longest edge <= 1440 px, quality 85%) for [me.onvo.domain.repository.StoriesRepository.createStory].
 */
internal expect suspend fun decodeStoryImageBitmap(localPath: String): ImageBitmap?

internal expect suspend fun writeCroppedStoryJpeg(bitmap: ImageBitmap): String?

internal fun storyTargetPixels(width: Int, height: Int, maxEdge: Int = 1440): Pair<Int, Int> {
    if (width <= 0 || height <= 0 || maxEdge <= 0) return 1 to 1
    val scale = min(1.0, min(maxEdge.toDouble() / width, maxEdge.toDouble() / height))
    return (width * scale).roundToInt().coerceAtLeast(1) to (height * scale).roundToInt().coerceAtLeast(1)
}
