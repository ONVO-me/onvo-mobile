package me.onvo.feature.compose.picture

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntSize

/**
 * Reads and writes pictures. Everything here takes a moment, so call it off the main thread.
 *
 * The result is upright, whatever the camera wrote about how it was held.
 *
 * @param longest the longer side of the result is at most about this many pixels, so that twenty
 * photos of a new phone do not fill the memory.
 */
internal expect fun decodePicture(
    bytes: ByteArray,
    longest: Int,
): ImageBitmap?

/** The upright size, without reading the whole picture. */
internal expect fun pictureSize(bytes: ByteArray): IntSize?

/** @param quality from 0 to 100. */
internal expect fun ImageBitmap.encodeJpeg(quality: Int = 88): ByteArray

internal expect fun ImageBitmap.encodePng(): ByteArray
