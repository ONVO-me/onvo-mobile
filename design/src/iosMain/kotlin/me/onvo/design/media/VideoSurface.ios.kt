@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package me.onvo.design.media

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.UIKitViewController
import me.onvo.platform.media.IosVideoPlayer
import me.onvo.platform.media.VideoPlayer
import platform.AVKit.AVPlayerViewController

@Composable
internal actual fun PlatformVideoSurface(
    player: VideoPlayer,
    modifier: Modifier,
) {
    val iosPlayer = player as? IosVideoPlayer
    if (iosPlayer != null) {
        val controller =
            remember(iosPlayer) {
                AVPlayerViewController().apply {
                    this.player = iosPlayer.avPlayer
                    showsPlaybackControls = false
                }
            }
        UIKitViewController(factory = { controller }, modifier = modifier)
    } else {
        Box(modifier.background(Color.Black))
    }
}
