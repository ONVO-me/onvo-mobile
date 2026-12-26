package me.onvo.feature.extras.music

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.toImmutableList
import me.onvo.design.components.Choice
import me.onvo.design.components.SegmentedPills
import me.onvo.design.components.Slider
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.Spinner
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

/** The full player: artwork, controls, and below them the queue, the lyrics and more of the artist. */
@Composable
internal fun NowPlaying(
    state: NowPlayingState,
    position: State<Long>,
    onIntent: (NowPlayingIntent) -> Unit,
    onClose: () -> Unit,
) {
    val track = state.music.current ?: return
    Column(Modifier.fillMaxSize()) {
        SheetHeader(tr("tools.music.nowPlaying"), onClose = onClose)
        BoxWithConstraints(Modifier.weight(1f)) {
            if (maxWidth > maxHeight && maxWidth >= 600.dp) {
                Row(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) { Stage(track, state.music, position, onIntent, artSize = 200) }
                    LazyColumn(Modifier.weight(1f).fillMaxHeight(), contentPadding = PaddingValues(bottom = OnvoSpacing.xl)) {
                        nowPlayingTab(state, track, onIntent)
                    }
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = OnvoSpacing.xl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    item("stage") {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Stage(track, state.music, position, onIntent, artSize = 320)
                        }
                    }
                    nowPlayingTab(state, track, onIntent)
                }
            }
        }
    }
}

@Composable
private fun Stage(
    track: Track,
    music: MusicState,
    position: State<Long>,
    onIntent: (NowPlayingIntent) -> Unit,
    artSize: Int,
) {
    // The cover steps back a little while the music rests.
    val scale by animateFloatAsState(if (music.isPlaying || music.isBuffering) 1f else 0.92f, OnvoTheme.motion.layout())
    RemoteImage(
        track.artworkUrl,
        null,
        Modifier
            .padding(horizontal = OnvoSpacing.xl, vertical = OnvoSpacing.md)
            .widthIn(max = artSize.dp)
            .fillMaxWidth()
            .aspectRatio(1f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }.clip(OnvoShape.card)
            .artEdge(OnvoShape.card),
        placeholder = ImagePlaceholder.Tone(track.title),
        isCritical = true,
    )
    Column(
        Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = OnvoSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            track.title,
            Modifier.semantics { heading() },
            style = OnvoTheme.type.title2.copy(textDirection = TextDirection.Content),
            color = OnvoTheme.colors.text,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        val by = listOfNotNull(track.artist.ifBlank { null }, track.album).joinToString(" · ")
        if (by.isNotEmpty()) {
            Text(
                by,
                Modifier.padding(top = OnvoSpacing.xs),
                style = OnvoTheme.type.callout.copy(textDirection = TextDirection.Content),
                color = OnvoTheme.colors.textSecondary,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Timeline(music, position) { onIntent(NowPlayingIntent.Seek(it)) }
        Controls(music, onIntent)
        PreviewNote(track, music)
    }
}

@Composable
private fun Timeline(
    music: MusicState,
    position: State<Long>,
    onSeek: (Long) -> Unit,
) {
    // The place under the finger. The song jumps there when the finger leaves.
    var touched by remember(music.current?.id) { mutableStateOf<Float?>(null) }
    val total = music.durationMs
    val shown = touched?.toLong() ?: position.value.coerceAtMost(total)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(Modifier.fillMaxWidth().padding(top = OnvoSpacing.md)) {
            Slider(
                value = if (total > 0) shown.toFloat() else 0f,
                onChange = { touched = it },
                label = tr("tools.music.position"),
                range = 0f..total.coerceAtLeast(1).toFloat(),
                valueText = tr("media.timeOf", "time" to playTime(shown), "total" to playTime(total)),
                enabled = total > 0,
                onChangeFinished = {
                    touched?.let { onSeek(it.toLong()) }
                    touched = null
                },
            )
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                val style = OnvoTheme.type.caption.copy(fontFeatureSettings = "tnum")
                Text(playTime(shown), style = style, color = OnvoTheme.colors.textSecondary)
                Text(playTime(total), style = style, color = OnvoTheme.colors.textSecondary)
            }
        }
    }
}

@Composable
private fun Controls(
    music: MusicState,
    onIntent: (NowPlayingIntent) -> Unit,
) {
    // Also from left to right: "next" points where the time goes.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            Modifier.padding(vertical = OnvoSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(OnvoIcon.Previous, tr("tools.music.previous"), { onIntent(NowPlayingIntent.Previous) }, isOn = true, size = 56.dp)
            val label =
                tr(
                    if (music.hasFailed) {
                        "common.retry"
                    } else if (music.isPlaying) {
                        "media.pause"
                    } else {
                        "media.play"
                    },
                )
            val icon =
                if (music.hasFailed) {
                    OnvoIcon.Refresh
                } else if (music.isPlaying) {
                    OnvoIcon.Pause
                } else {
                    OnvoIcon.Play
                }
            Box(contentAlignment = Alignment.Center) {
                IconButton(
                    icon,
                    label,
                    { onIntent(NowPlayingIntent.Toggle) },
                    surface = IconButtonSurface.Action,
                    isOn = true,
                    size = 72.dp,
                )
                if (music.isBuffering) Spinner(Modifier.size(84.dp))
            }
            IconButton(
                OnvoIcon.Next,
                tr("tools.music.next"),
                { onIntent(NowPlayingIntent.Next) },
                isOn = true,
                enabled = music.hasNext,
                size = 56.dp,
            )
        }
    }
}

/** Says why the song ends so soon, and where the rest is. */
@Composable
private fun PreviewNote(
    track: Track,
    music: MusicState,
) {
    val system = LocalUriHandler.current
    val full = track.fullDurationMs
    val words =
        when {
            music.hasFailed -> tr("tools.music.failedHint")
            full != null -> tr("tools.music.previewOf", "total" to playTime(full))
            else -> tr("tools.music.preview")
        }
    Text(words, style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary, textAlign = TextAlign.Center)
    track.url?.let { url ->
        OnvoButton(
            tr("tools.music.openFull"),
            { system.openSafely(url) },
            Modifier.padding(top = OnvoSpacing.sm),
            icon = OnvoIcon.ArrowUpRight,
            kind = ButtonKind.Secondary,
            size = ButtonSize.Small,
        )
    }
}

@Composable
internal fun NowPlayingTabs(
    tab: NowPlayingTab,
    onSelect: (NowPlayingTab) -> Unit,
) {
    SegmentedPills(
        tab,
        listOf(
            Choice(NowPlayingTab.Queue, tr("tools.music.queue")),
            Choice(NowPlayingTab.Lyrics, tr("tools.music.lyrics")),
            Choice(NowPlayingTab.Related, tr("tools.music.related")),
        ).toImmutableList(),
        onSelect,
        Modifier.padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
        fullWidth = true,
    )
}

/** "1:05", like on every player. */
internal fun playTime(milliseconds: Long): String {
    val seconds = (milliseconds / 1000).coerceAtLeast(0)
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}
