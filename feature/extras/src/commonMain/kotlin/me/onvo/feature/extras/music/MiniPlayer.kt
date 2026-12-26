package me.onvo.feature.extras.music

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetStyle
import me.onvo.design.controls.Spinner
import me.onvo.design.controls.pressable
import me.onvo.design.glass.glass
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.ImagePlaceholder
import me.onvo.design.media.RemoteImage
import me.onvo.design.media.artEdge
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.media.MusicState
import me.onvo.domain.media.Track
import org.koin.compose.viewmodel.koinViewModel

/** The capsule above the bottom bar, for `Slot.MiniMusic`. A tap opens the whole player. */
@Composable
internal fun MiniPlayerSlot() {
    val model = koinViewModel<NowPlayingViewModel>()
    val state by model.state.collectAsStateWithLifecycle()
    val position = model.position.collectAsStateWithLifecycle()
    var isOpen by rememberSaveable { mutableStateOf(false) }
    MiniPlayer(state.music, position, model::onIntent, { isOpen = true })
    if (isOpen && state.music.current != null) {
        OnvoSheet({ isOpen = false }, SheetStyle.Tall) { NowPlaying(state, position, model::onIntent) { isOpen = false } }
    }
}

@Composable
internal fun MiniPlayer(
    music: MusicState,
    position: State<Long>,
    onIntent: (NowPlayingIntent) -> Unit,
    onOpen: () -> Unit,
) {
    // The last song stays in the capsule while it leaves.
    var last by remember { mutableStateOf(music) }
    SideEffect { if (music.current != null) last = music }
    val shown = if (music.current != null) music else last
    AnimatedVisibility(music.current != null, enter = OnvoTheme.motion.rise, exit = OnvoTheme.motion.sink) {
        shown.current?.let { Capsule(it, shown, position, onIntent, onOpen) }
    }
}

@Composable
private fun Capsule(
    track: Track,
    music: MusicState,
    position: State<Long>,
    onIntent: (NowPlayingIntent) -> Unit,
    onOpen: () -> Unit,
) {
    val colors = OnvoTheme.colors
    val spoken = tr("feed.a11y.song", "title" to track.title) + ", " + track.artist
    Box(Modifier.fillMaxWidth(), Alignment.Center) {
        Row(
            Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .glass(shape = OnvoShape.xxl)
                .clip(OnvoShape.xxl)
                .drawWithContent {
                    drawContent()
                    val share = if (music.durationMs > 0) (position.value.toFloat() / music.durationMs).coerceIn(0f, 1f) else 0f
                    // Time runs from left to right in every language, as on every player.
                    val y = size.height - 1.dp.toPx()
                    if (share > 0) drawLine(colors.ring, Offset(0f, y), Offset(size.width * share, y), 2.dp.toPx())
                }.heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .pressable(onOpen, label = tr("tools.music.openPlayer"))
                    .semantics(mergeDescendants = true) { contentDescription = spoken }
                    .padding(start = OnvoSpacing.sm, end = OnvoSpacing.xs, top = 6.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RemoteImage(
                    track.artworkUrl,
                    null,
                    Modifier.size(40.dp).clip(OnvoShape.md).artEdge(OnvoShape.md),
                    placeholder = ImagePlaceholder.Tone(track.title),
                )
                Column(Modifier.weight(1f)) {
                    MiniLine(track.title, isTitle = true)
                    MiniLine(if (music.hasFailed) tr("tools.music.failed") else track.artist, isTitle = false)
                }
            }
            PlayPause(music, { onIntent(NowPlayingIntent.Toggle) })
            if (music.hasNext) IconButton(OnvoIcon.Next, tr("tools.music.next"), { onIntent(NowPlayingIntent.Next) })
            IconButton(OnvoIcon.Close, tr("tools.music.stop"), { onIntent(NowPlayingIntent.Stop) })
        }
    }
}

@Composable
private fun MiniLine(
    text: String,
    isTitle: Boolean,
) {
    if (text.isBlank()) return
    val style = if (isTitle) OnvoTheme.type.label else OnvoTheme.type.caption
    Text(
        text,
        style = style.copy(textDirection = TextDirection.Content),
        color = if (isTitle) OnvoTheme.colors.text else OnvoTheme.colors.textSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun PlayPause(
    music: MusicState,
    onToggle: () -> Unit,
) {
    if (music.isBuffering) {
        Box(Modifier.size(48.dp), Alignment.Center) { Spinner() }
        return
    }
    when {
        music.hasFailed -> IconButton(OnvoIcon.Refresh, tr("common.retry"), onToggle)
        music.isPlaying -> IconButton(OnvoIcon.Pause, tr("media.pause"), onToggle, isOn = true)
        else -> IconButton(OnvoIcon.Play, tr("media.play"), onToggle, isOn = true)
    }
}
