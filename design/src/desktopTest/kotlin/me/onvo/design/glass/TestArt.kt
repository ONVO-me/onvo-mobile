package me.onvo.design.glass

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import org.jetbrains.skia.Image as SkiaImage

/** Pictures of our own games, because glass over flat colors says little. */
enum class TestArt(
    private val file: String,
) {
    Mosslight("mosslight.jpg"),
    Nightfall("nightfall.jpg"),
    Play("play.jpg"),
    ;

    val bitmap: ImageBitmap by lazy {
        val bytes = checkNotNull(javaClass.getResourceAsStream("/art/$file")).use { it.readBytes() }
        SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap()
    }
}

@Composable
fun Art(
    art: TestArt,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    val bitmap = remember(art) { art.bitmap }
    Image(bitmap, null, modifier, contentScale = ContentScale.Crop)
}
