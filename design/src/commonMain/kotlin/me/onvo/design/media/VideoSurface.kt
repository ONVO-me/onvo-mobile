package me.onvo.design.media

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import me.onvo.platform.media.VideoPlayer
import me.onvo.platform.media.VideoPlayerFactory

/** A player for one video. It is released when it leaves the composition or the address changes. */
@Composable
fun rememberVideoPlayer(
    url: String,
    loops: Boolean = false,
): VideoPlayer {
    val player = remember(url, loops) { VideoPlayerFactory().create() }
    DisposableEffect(player) {
        MediaUrl.resolve(url)?.let { player.load(it, loops) }
        onDispose { player.release() }
    }
    return player
}

/**
 * A video without controls: the poster first, then the moving picture on top of it. It plays only
 * while the app is in front. Where there is no player, as on the desktop, the poster stays.
 *
 * @param contentScale [ContentScale.Crop] fills the space, everything else shows all of the video.
 */
@Composable
fun VideoSurface(
    player: VideoPlayer,
    poster: String?,
    isPlaying: Boolean,
    isMuted: Boolean,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val state by player.state.collectAsStateWithLifecycle()
    val isInFront by rememberIsInFront()
    LaunchedEffect(player, isMuted) { player.setMuted(isMuted) }
    LaunchedEffect(player, isPlaying, isInFront) { if (isPlaying && isInFront) player.play() else player.pause() }

    Box(modifier.clipToBounds()) {
        if (poster != null && !state.hasFrame) {
            RemoteImage(poster, null, Modifier.fillMaxSize(), contentScale, ImagePlaceholder.None)
        }
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val aspect = state.aspect ?: (maxWidth / maxHeight)
            val whole = min(maxWidth, maxHeight * aspect)
            val filled = max(maxWidth, maxHeight * aspect)
            val width = if (contentScale == ContentScale.Crop) filled else whole
            // The surface is black until the first picture arrives.
            PlatformVideoSurface(
                player,
                Modifier.requiredSize(width, width / aspect).graphicsLayer { alpha = if (state.hasFrame) 1f else 0f },
            )
        }
    }
}

@Composable
internal fun rememberIsInFront(): State<Boolean> {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    return rememberUpdatedState(lifecycle.isAtLeast(Lifecycle.State.STARTED))
}

/** Direct stretched video surface for custom-placed/clipped story video layers. */
@Composable
fun RawVideoSurface(
    player: VideoPlayer,
    modifier: Modifier = Modifier,
) = PlatformVideoSurface(player, modifier)

/** The system's view for moving pictures. It stretches the video to its size. */
@Composable
internal expect fun PlatformVideoSurface(
    player: VideoPlayer,
    modifier: Modifier,
)
