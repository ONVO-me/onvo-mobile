package me.onvo.feature.share

import androidx.compose.ui.graphics.ImageBitmap

/** Null when the picture could not be written. Runs outside of the main thread. */
internal expect suspend fun ImageBitmap.png(): ByteArray?
