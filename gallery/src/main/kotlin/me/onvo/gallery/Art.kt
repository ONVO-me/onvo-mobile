package me.onvo.gallery

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext

private val files = listOf("mosslight.jpg", "nightfall.jpg", "play.jpg")
private val loaded = HashMap<Int, ImageBitmap>()

@Composable
fun Art(
    index: Int,
    modifier: Modifier = Modifier,
) {
    val assets = LocalContext.current.assets
    val bitmap =
        remember(index) {
            loaded.getOrPut(index % files.size) {
                assets.open("art/${files[index % files.size]}").use { BitmapFactory.decodeStream(it) }.asImageBitmap()
            }
        }
    Image(bitmap, null, modifier, contentScale = ContentScale.Crop)
}
