package me.onvo.ui.feature.settings

import androidx.compose.ui.graphics.ImageBitmap

internal expect fun decodeImageBitmapOrNull(bytes: ByteArray): ImageBitmap?
