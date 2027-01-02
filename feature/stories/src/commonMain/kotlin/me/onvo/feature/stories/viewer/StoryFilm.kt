package me.onvo.feature.stories.viewer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import me.onvo.design.media.ImagePlaceholder
import me.onvo.design.media.RawVideoSurface
import me.onvo.design.media.RemoteImage
import me.onvo.design.media.VideoSurface
import me.onvo.domain.stories.StoryFrameShape
import me.onvo.domain.stories.StorySize
import me.onvo.domain.stories.StoryVideo
import me.onvo.platform.media.VideoPlayerFactory
import me.onvo.platform.media.VideoState
import me.onvo.platform.network.NetworkStatus
import org.koin.compose.koinInject

/**
 * The video layer of a story, over its poster picture (`StoryFilm.swift`).
 * Plays in sync with [StoryPlayback], honors freeform [StoryVideo.place] + transparent PNG
 * [StoryVideo.overlayUrl], and selects [StoryVideo.lightUrl] on metered/constrained networks.
 */
@Composable
internal fun StoryFilm(
    video: StoryVideo,
    playback: StoryPlayback,
    storyId: String,
    clock: () -> Long,
    onReady: () -> Unit,
    modifier: Modifier = Modifier,
    network: NetworkStatus = koinInject(),
) {
    val player = remember(video.url) { VideoPlayerFactory().create() }
    var isShown by remember(video.url) { mutableStateOf(false) }
    var readySent by remember(video.url) { mutableStateOf(false) }
    val isCurrent = playback.current == storyId
    val fills = abs(video.width.toDouble() / maxOf(video.height, 1).toDouble() / (9.0 / 16.0) - 1.0) <= 0.12

    DisposableEffect(player) {
        onDispose {
            player.pause()
            player.release()
        }
    }

    LaunchedEffect(video.url, player) {
        val constrained = network.isConstrained.value
        val address = if (constrained) video.lightUrl else video.url
        player.load(address.ifBlank { video.url })
        player.state.collect { state ->
            when (state) {
                VideoState.Ready, VideoState.Playing, VideoState.Paused, VideoState.Ended -> {
                    isShown = true
                    if (!readySent) {
                        readySent = true
                        onReady()
                    }
                }
                VideoState.Failed -> {
                    if (!readySent) {
                        readySent = true
                        onReady()
                    }
                }
                else -> Unit
            }
        }
    }

    // Keep playback position within 350ms of the story progress bar.
    LaunchedEffect(isCurrent, playback.run, playback.isRunning, isShown) {
        if (!isCurrent || !playback.isRunning || !isShown) {
            player.pause()
            return@LaunchedEffect
        }
        val expectedMs = playback.elapsed(clock())
        val actualMs = player.currentPositionMs()
        if (abs(actualMs - expectedMs) > 350L) {
            player.seekExact(expectedMs)
        }
        player.play()
    }

    val density = LocalDensity.current
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(
            modifier =
                modifier
                    .clipToBounds()
                    .alpha(if (isShown) 1f else 0f)
                    .clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            // Story canvas is 9:16; center-crop it to the card just like story photos.
            val widthPx = maxOf(constraints.maxWidth.toDouble(), constraints.maxHeight.toDouble() * 9.0 / 16.0)
            val heightPx = widthPx * 16.0 / 9.0
            val space = StorySize(widthPx, heightPx)
            val spaceW = with(density) { widthPx.toFloat().toDp() }
            val spaceH = with(density) { heightPx.toFloat().toDp() }

            Box(Modifier.requiredSize(spaceW, spaceH)) {
                val place = video.place
                if (place != null) {
                    val mediaSize = StorySize(video.width.toDouble().coerceAtLeast(1.0), video.height.toDouble().coerceAtLeast(1.0))
                    val drawn = place.size(mediaSize, space)
                    val center = place.center(space)
                    val covers = place.covers(space, mediaSize)
                    val radiusPx = if (covers) 0.0 else StoryFrameShape.radius(space) * minOf(1.0, place.scale)
                    val drawnW = with(density) { drawn.width.toFloat().toDp() }
                    val drawnH = with(density) { drawn.height.toFloat().toDp() }
                    val radiusDp = with(density) { radiusPx.toFloat().toDp() }
                    val leftPx = (center.x - drawn.width / 2.0).roundToInt()
                    val topPx = (center.y - drawn.height / 2.0).roundToInt()
                    val degrees = (place.angle * 180.0 / PI).toFloat()

                    RawVideoSurface(
                        player = player,
                        modifier =
                            Modifier
                                .offset { IntOffset(leftPx, topPx) }
                                .requiredSize(drawnW, drawnH)
                                .rotate(degrees)
                                .clip(RoundedCornerShape(radiusDp)),
                    )
                } else {
                    val aspect = (video.width.toFloat() / video.height.coerceAtLeast(1).toFloat()).coerceIn(0.25f, 4f)
                    if (fills) {
                        RawVideoSurface(player = player, modifier = Modifier.fillMaxSize())
                    } else {
                        VideoSurface(
                            player = player,
                            aspectRatio = aspect,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                }

                video.overlayUrl?.takeIf { it.isNotBlank() }?.let { overlay ->
                    RemoteImage(
                        url = overlay,
                        label = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.FillBounds,
                        placeholder = ImagePlaceholder.None,
                    )
                }
            }
        }
    }
}
