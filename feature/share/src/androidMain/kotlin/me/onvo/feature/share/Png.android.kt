package me.onvo.feature.share

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal actual suspend fun ImageBitmap.png(): ByteArray? = withContext(Dispatchers.Default) {
    val bytes = ByteArrayOutputStream()
    if (asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, bytes)) bytes.toByteArray() else null
}
