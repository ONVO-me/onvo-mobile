package me.onvo.design.media

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.pressable
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing

/**
 * A video in a list. It plays without sound while most of it is visible, one at a time, and gives
 * its player back when it leaves. A tap opens it full screen.
 */
@Composable
fun VideoEmbed(
    item: MediaItem,
    modifier: Modifier = Modifier,
    maxHeight: Dp = 360.dp,
    viewer: MediaViewerState = rememberMediaViewer(),
) {
    val stage = LocalVideoStage.current
    val me = remember { Any() }
    val plays = LocalVideoAutoplay.current && !LocalReduceMotion.current && stage.current === me
    val label = item.label ?: tr("media.video")
    DisposableEffect(stage, me) { onDispose { stage.leave(me) } }
    Box(
        modifier
            .then(single(item.aspect, maxHeight))
            .onVisibilityChanged(
                minDurationMs = SETTLE_MILLIS,
                minFractionVisible = MOSTLY,
            ) { if (it) stage.enter(me) else stage.leave(me) }
            .mediaViewerSource(viewer, item.id, OnvoRadius.xl)
            .clip(OnvoShape.xl)
            .background(Color.Black),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .pressable({ viewer.open(listOf(item), item.id) }, label = tr("media.openHint"), scale = 1f)
                .semantics { contentDescription = label },
        ) {
            if (plays) {
                InlineVideo(item, stage)
            } else {
                if (item.poster != null) RemoteImage(item.poster, null, Modifier.fillMaxSize(), placeholder = ImagePlaceholder.None)
                PlayMark(Modifier.align(Alignment.Center))
            }
            Box(Modifier.fillMaxSize().artEdge(OnvoShape.xl))
        }
        if (plays) {
            IconButton(
                icon = if (stage.isMuted) OnvoIcon.SpeakerOff else OnvoIcon.Speaker,
                label = tr(if (stage.isMuted) "media.soundOn" else "media.soundOff"),
                onClick = { stage.isMuted = !stage.isMuted },
                modifier = Modifier.align(Alignment.BottomEnd).padding(OnvoSpacing.sm),
                surface = IconButtonSurface.GlassClear,
                size = 36.dp,
            )
        }
    }
}

@Composable
private fun InlineVideo(
    item: MediaItem,
    stage: VideoStage,
) {
    val player = rememberVideoPlayer(item.url, loops = true)
    val state by player.state.collectAsStateWithLifecycle()
    VideoSurface(player, item.poster, isPlaying = true, isMuted = stage.isMuted, modifier = Modifier.fillMaxSize())
    if (state.hasFailed) Gone()
}

private const val SETTLE_MILLIS = 200L
private const val MOSTLY = 0.6f
