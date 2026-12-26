package me.onvo.design.media

import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import me.onvo.platform.media.VideoPlayer

/** A `TextureView`, because it can be clipped, faded and moved like everything else on the page. */
@Composable
internal actual fun PlatformVideoSurface(
    player: VideoPlayer,
    modifier: Modifier,
) {
    key(player) {
        AndroidView(
            factory = { context -> TextureView(context).apply { isOpaque = false }.also(player::attach) },
            modifier = modifier,
            onRelease = { player.attach(null) },
        )
    }
}
