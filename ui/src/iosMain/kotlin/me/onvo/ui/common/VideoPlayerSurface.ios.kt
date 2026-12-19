@file:OptIn(ExperimentalForeignApi::class)

package me.onvo.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitViewController
import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.pause
import platform.AVFoundation.replaceCurrentItemWithPlayerItem
import platform.AVKit.AVPlayerViewController
import platform.Foundation.NSURL

@Composable
actual fun VideoPlayerSurface(
    url: String,
    modifier: Modifier,
) {
    val controller =
        remember(url) {
            val player =
                NSURL.URLWithString(url)?.let { nsUrl ->
                    AVPlayer.playerWithPlayerItem(AVPlayerItem.playerItemWithURL(nsUrl))
                } ?: AVPlayer()
            AVPlayerViewController().apply {
                this.player = player
                showsPlaybackControls = true
            }
        }

    DisposableEffect(controller) {
        onDispose {
            controller.player?.pause()
            controller.player?.replaceCurrentItemWithPlayerItem(null)
            controller.player = null
        }
    }

    UIKitViewController(
        factory = { controller },
        modifier = modifier,
    )
}
