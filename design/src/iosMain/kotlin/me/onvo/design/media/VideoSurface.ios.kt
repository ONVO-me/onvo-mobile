@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package me.onvo.design.media

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.readValue
import me.onvo.platform.media.IosVideoPlayer
import me.onvo.platform.media.VideoPlayer
import platform.AVFoundation.AVLayerVideoGravityResize
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerLayer
import platform.CoreGraphics.CGRectZero
import platform.UIKit.UIColor
import platform.UIKit.UIView

@Composable
internal actual fun PlatformVideoSurface(
    player: VideoPlayer,
    modifier: Modifier,
) {
    val iosPlayer = player as? IosVideoPlayer
    if (iosPlayer != null) {
        UIKitView(
            factory = { PlayerLayerView(iosPlayer.avPlayer) },
            update = { view -> view.setPlayer(iosPlayer.avPlayer) },
            modifier = modifier,
        )
    } else {
        Box(modifier.background(Color.Black))
    }
}

private class PlayerLayerView(
    player: AVPlayer,
) : UIView(frame = CGRectZero.readValue()) {
    private val playerLayer =
        AVPlayerLayer.playerLayerWithPlayer(player).apply {
            videoGravity = AVLayerVideoGravityResize
        }

    init {
        backgroundColor = UIColor.clearColor
        userInteractionEnabled = false
        layer.addSublayer(playerLayer)
    }

    fun setPlayer(player: AVPlayer) {
        if (playerLayer.player !== player) playerLayer.player = player
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        playerLayer.frame = bounds
    }
}
