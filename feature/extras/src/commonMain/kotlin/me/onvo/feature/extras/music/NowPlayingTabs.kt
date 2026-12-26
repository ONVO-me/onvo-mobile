package me.onvo.feature.extras.music

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.net.WebAddress
import me.onvo.core.state.LoadState
import me.onvo.design.components.EmptyState
import me.onvo.design.components.InlineErrorState
import me.onvo.design.components.SkeletonList
import me.onvo.design.components.SkeletonRow
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.domain.media.MusicState
import me.onvo.domain.media.Track

internal fun LazyListScope.nowPlayingTab(
    state: NowPlayingState,
    track: Track,
    onIntent: (NowPlayingIntent) -> Unit,
) {
    item("tabs") { NowPlayingTabs(state.tab) { onIntent(NowPlayingIntent.Show(it)) } }
    when (state.tab) {
        NowPlayingTab.Queue ->
            itemsIndexed(state.music.queue, key = { _, item -> "queue/" + item.id }) { index, item ->
                QueueRow(item, index, state.music, onIntent)
            }
        NowPlayingTab.Lyrics -> item("lyrics") { Lyrics(track) }
        NowPlayingTab.Related -> related(state, track, onIntent)
    }
}

@Composable
private fun LazyItemScope.QueueRow(
    track: Track,
    index: Int,
    music: MusicState,
    onIntent: (NowPlayingIntent) -> Unit,
) {
    var isOpen by remember { mutableStateOf(false) }
    TrackRow(track, music, index == music.index, { onIntent(NowPlayingIntent.SkipTo(index)) }, Modifier.animateItem()) {
        Box {
            IconButton(OnvoIcon.More, tr("tools.music.options", "title" to track.title), { isOpen = true })
            OnvoMenu(
                isOpen,
                { isOpen = false },
                listOf(
                    MenuEntry(tr("tools.music.moveUp"), OnvoIcon.ArrowUp, isEnabled = index > 0) {
                        onIntent(NowPlayingIntent.Move(index, index - 1))
                    },
                    MenuEntry(tr("tools.music.moveDown"), OnvoIcon.ArrowDown, isEnabled = index < music.queue.lastIndex) {
                        onIntent(NowPlayingIntent.Move(index, index + 1))
                    },
                    MenuEntry(tr("tools.music.remove"), OnvoIcon.Trash, isDestructive = true, startsSection = true) {
                        onIntent(NowPlayingIntent.Remove(track.id))
                    },
                ).toImmutableList(),
            )
        }
    }
}

/** Nobody gives us the words of a song, so the page says it and helps to find them. */
@Composable
private fun Lyrics(track: Track) {
    val system = LocalUriHandler.current
    EmptyState(tr("tools.music.noLyrics"), icon = OnvoIcon.Lyrics, message = tr("tools.music.noLyricsHint")) {
        val words = WebAddress.encode("${track.title} ${track.artist} lyrics")
        OnvoButton(
            tr("tools.music.findLyrics"),
            { system.openSafely("https://www.google.com/search?q=$words") },
            icon = OnvoIcon.Search,
            kind = ButtonKind.Secondary,
        )
    }
}

private fun LazyListScope.related(
    state: NowPlayingState,
    track: Track,
    onIntent: (NowPlayingIntent) -> Unit,
) {
    when (val related = state.related) {
        LoadState.Idle, LoadState.Loading -> item("related-loading") { SkeletonList(4) { SkeletonRow() } }
        is LoadState.Failed ->
            item("related-failed") { InlineErrorState(related.problem, { onIntent(NowPlayingIntent.RetryRelated) }) }
        is LoadState.Loaded -> {
            val others = related.content.filter { it.id != track.id }
            if (others.isEmpty()) {
                item("related-none") { EmptyState(tr("tools.music.noRelated"), icon = OnvoIcon.Music) }
            }
            itemsIndexed(others, key = { _, item -> "related/" + item.id }) { _, item ->
                val isWaiting = state.music.queue.any { it.id == item.id }
                TrackRow(item, state.music, isCurrent = false, { onIntent(NowPlayingIntent.PlayRelated(item)) }) {
                    IconButton(
                        if (isWaiting) OnvoIcon.Check else OnvoIcon.Plus,
                        tr(if (isWaiting) "tools.music.inQueue" else "tools.music.addTitle", "title" to item.title),
                        { onIntent(NowPlayingIntent.Add(item)) },
                        enabled = !isWaiting,
                    )
                }
            }
        }
    }
}
