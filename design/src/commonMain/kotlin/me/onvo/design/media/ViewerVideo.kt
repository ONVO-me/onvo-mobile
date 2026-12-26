package me.onvo.design.media

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.Spinner
import me.onvo.design.glass.GlassVariant
import me.onvo.design.glass.glass
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing

/** A video page of the viewer. It plays with sound while it is the current page. */
@Composable
internal fun ViewerVideo(
    item: MediaItem,
    isCurrent: Boolean,
    showsControls: Boolean,
    pull: PullListener,
    onTap: () -> Unit,
    onAspect: (Float) -> Unit,
    modifier: Modifier,
) {
    val zoom = remember(item.id) { ZoomState() }
    if (!isCurrent) {
        Box(modifier, contentAlignment = Alignment.Center) {
            if (item.poster != null) RemoteImage(item.poster, null, Modifier.fillMaxSize(), ContentScale.Fit, ImagePlaceholder.None)
            PlayMark()
        }
        return
    }
    val player = rememberVideoPlayer(item.url)
    val state by player.state.collectAsStateWithLifecycle()
    val position by player.position.collectAsStateWithLifecycle()
    var wantsToPlay by remember(item.id) { mutableStateOf(true) }
    LaunchedEffect(state.aspect) {
        state.aspect?.let {
            zoom.aspect = it
            onAspect(it)
        }
    }
    LaunchedEffect(state.hasEnded) { if (state.hasEnded) wantsToPlay = false }

    Box(modifier) {
        ZoomableBox(zoom, pull, onTap, Modifier.fillMaxSize()) {
            VideoSurface(player, item.poster, wantsToPlay, isMuted = false, Modifier.fillMaxSize(), ContentScale.Fit)
        }
        if (state.hasFailed) {
            Gone(tr("media.videoFailed"))
        } else if (state.isLoading && wantsToPlay) {
            Spinner(Modifier.align(Alignment.Center), size = 32.dp, color = Color.White)
        }
        AnimatedVisibility(
            visible = (showsControls || !wantsToPlay) && !state.hasFailed,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(OnvoMotion.fade()),
            exit = fadeOut(OnvoMotion.fade()),
        ) {
            Row(
                Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(OnvoSpacing.page)
                    .widthIn(max = OnvoSize.readable)
                    .fillMaxWidth()
                    .glass(GlassVariant.Clear, OnvoShape.pill)
                    .padding(start = 4.dp, end = OnvoSpacing.lg, top = 4.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    icon = if (wantsToPlay) OnvoIcon.Pause else OnvoIcon.Play,
                    label = tr(if (wantsToPlay) "media.pause" else "media.play"),
                    onClick = { wantsToPlay = !wantsToPlay },
                    isOn = true,
                    tint = Color.White,
                    surface = IconButtonSurface.Plain,
                )
                TimeBar(position, state.durationMs, player::seekTo, Color.White, Modifier.weight(1f))
            }
        }
    }
}

/** While something else has the screen, the videos of lists rest. */
@Composable
internal fun HoldVideos() {
    val stage = LocalVideoStage.current
    DisposableEffect(stage) {
        stage.hold()
        onDispose { stage.release() }
    }
}
