package me.onvo.shared.tools.drawing

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.awt.image.BufferedImage

internal actual fun imageOf(
    pixels: IntArray,
    width: Int,
    height: Int,
): ImageBitmap = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    .apply { setRGB(0, 0, width, height, pixels, 0, width) }
    .toComposeImageBitmap()
