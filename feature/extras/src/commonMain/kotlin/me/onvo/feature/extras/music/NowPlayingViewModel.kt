package me.onvo.feature.extras.music

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.core.state.LoadState
import me.onvo.core.text.trimmedTo
import me.onvo.domain.media.CatalogKind
import me.onvo.domain.media.CatalogRepository
import me.onvo.domain.media.MusicPlayer
import me.onvo.domain.media.MusicState
import me.onvo.domain.media.Track
import me.onvo.domain.media.track
import me.onvo.mvi.MviViewModel
import me.onvo.shared.tools.catalog.CatalogFinder

internal enum class NowPlayingTab { Queue, Lyrics, Related }

@Immutable
internal data class NowPlayingState(
    val music: MusicState = MusicState(),
    val tab: NowPlayingTab = NowPlayingTab.Queue,
    /** More from the artist of the current song. */
    val related: LoadState<ImmutableList<Track>> = LoadState.Idle,
)

internal sealed interface NowPlayingIntent {
    data object Toggle : NowPlayingIntent

    data object Next : NowPlayingIntent

    data object Previous : NowPlayingIntent

    data object Stop : NowPlayingIntent

    data class Seek(
        val positionMs: Long,
    ) : NowPlayingIntent

    data class Show(
        val tab: NowPlayingTab,
    ) : NowPlayingIntent

    data class SkipTo(
        val index: Int,
    ) : NowPlayingIntent

    data class Move(
        val from: Int,
        val to: Int,
    ) : NowPlayingIntent

    data class Remove(
        val id: String,
    ) : NowPlayingIntent

    /** Plays a song of the artist right now. The queue goes on after it. */
    data class PlayRelated(
        val track: Track,
    ) : NowPlayingIntent

    data class Add(
        val track: Track,
    ) : NowPlayingIntent

    data object RetryRelated : NowPlayingIntent
}

/** What the capsule and the full player show and do. The music itself lives in [MusicPlayer]. */
internal class NowPlayingViewModel(
    private val player: MusicPlayer,
    private val catalog: CatalogRepository,
) : MviViewModel<NowPlayingState, NowPlayingIntent, Nothing>(NowPlayingState(player.state.value)) {
    val position get() = player.position

    private var artist: String? = null
    private var request: Job? = null

    init {
        viewModelScope.launch {
            player.state.collect {
                update { copy(music = it) }
                loadRelated()
            }
        }
    }

    override fun onIntent(intent: NowPlayingIntent) {
        when (intent) {
            NowPlayingIntent.Toggle -> player.toggle()
            NowPlayingIntent.Next -> player.next()
            NowPlayingIntent.Previous -> player.previous()
            NowPlayingIntent.Stop -> player.stop()
            is NowPlayingIntent.Seek -> player.seekTo(intent.positionMs)
            is NowPlayingIntent.Show -> {
                update { copy(tab = intent.tab) }
                loadRelated()
            }
            is NowPlayingIntent.SkipTo -> if (intent.index == state.value.music.index) player.toggle() else player.skipTo(intent.index)
            is NowPlayingIntent.Move -> player.move(intent.from, intent.to)
            is NowPlayingIntent.Remove -> player.remove(intent.id)
            is NowPlayingIntent.PlayRelated -> {
                player.playNext(intent.track)
                player.next()
            }
            is NowPlayingIntent.Add -> player.add(intent.track)
            NowPlayingIntent.RetryRelated -> {
                artist = null
                loadRelated()
            }
        }
    }

    /** Asks only while somebody looks, and once for every artist. */
    private fun loadRelated() {
        val current = state.value.music.current
        if (state.value.tab != NowPlayingTab.Related || current == null) return
        // Several artists come in one text, and the first one is who people look for.
        val wanted = current.artist.substringBefore(',').trimmedTo(CatalogFinder.LONGEST)
        if (wanted == artist) return
        artist = wanted
        request?.cancel()
        if (wanted.length < CatalogFinder.SHORTEST) {
            update { copy(related = LoadState.Loaded(emptyList<Track>().toImmutableList())) }
            return
        }
        update { copy(related = LoadState.Loading) }
        request =
            viewModelScope.launch {
                val found =
                    when (val answer = catalog.search(CatalogKind.Song, wanted)) {
                        is AppResult.Success ->
                            LoadState.Loaded(
                                answer.value
                                    .mapNotNull { it.track }
                                    .distinctBy { it.id }
                                    .toImmutableList(),
                            )
                        is AppResult.Failure -> LoadState.Failed(answer.error)
                    }
                update { copy(related = found) }
            }
    }
}
