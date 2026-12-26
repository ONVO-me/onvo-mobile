package me.onvo.shared.tools

import androidx.compose.ui.graphics.ImageBitmap

/** Takes a moment for a large picture. Call it off the main thread. */
internal expect fun ImageBitmap.encodePng(): ByteArray
