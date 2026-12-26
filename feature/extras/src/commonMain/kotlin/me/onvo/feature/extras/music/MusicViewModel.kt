package me.onvo.feature.extras.music

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import me.onvo.core.state.value
import me.onvo.domain.media.CatalogItem
import me.onvo.domain.media.CatalogKind
import me.onvo.domain.media.CatalogRepository
import me.onvo.domain.media.MusicPlayer
import me.onvo.domain.media.MusicState
import me.onvo.domain.media.track
import me.onvo.mvi.MviViewModel
import me.onvo.shared.tools.catalog.CatalogFinder
import me.onvo.shared.tools.catalog.CatalogSearch

@Immutable
internal data class MusicScreenState(
    val search: CatalogSearch = CatalogSearch(CatalogKind.Song),
    val music: MusicState = MusicState(),
)

internal sealed interface MusicIntent {
    data class Type(
        val query: String,
    ) : MusicIntent

    data object Retry : MusicIntent

    /** Plays the list from this song on, or pauses it when it is the one that plays. */
    data class Play(
        val item: CatalogItem,
    ) : MusicIntent

    data class PlayNext(
        val item: CatalogItem,
    ) : MusicIntent

    data class AddToQueue(
        val item: CatalogItem,
    ) : MusicIntent

    data class SkipTo(
        val index: Int,
    ) : MusicIntent
}

internal sealed interface MusicEffect {
    /** There is no preview, but the service has the whole song. */
    data class OpenSong(
        val url: String,
    ) : MusicEffect

    /** @property text the key of what happened. */
    data class Say(
        val text: String,
        val isError: Boolean = false,
    ) : MusicEffect
}

internal class MusicViewModel(
    query: String?,
    catalog: CatalogRepository,
    private val player: MusicPlayer,
) : MviViewModel<MusicScreenState, MusicIntent, MusicEffect>(MusicScreenState(music = player.state.value)) {
    private val finder = CatalogFinder(viewModelScope, catalog, CatalogKind.Song, query.orEmpty())

    init {
        viewModelScope.launch { finder.state.collect { update { copy(search = it) } } }
        viewModelScope.launch { player.state.collect { update { copy(music = it) } } }
    }

    override fun onIntent(intent: MusicIntent) {
        when (intent) {
            is MusicIntent.Type -> finder.type(intent.query)
            MusicIntent.Retry -> finder.retry()
            is MusicIntent.Play -> play(intent.item)
            is MusicIntent.PlayNext ->
                intent.item.track?.let {
                    player.playNext(it)
                    send(MusicEffect.Say("tools.music.addedNext"))
                }
            is MusicIntent.AddToQueue ->
                intent.item.track?.let {
                    player.add(it)
                    send(MusicEffect.Say("tools.music.addedLast"))
                }
            is MusicIntent.SkipTo -> if (intent.index == state.value.music.index) player.toggle() else player.skipTo(intent.index)
        }
    }

    private fun play(item: CatalogItem) {
        val track = item.track
        val page = item.url
        when {
            track != null &&
                player.state.value.current
                    ?.id == track.id -> player.toggle()
            track != null -> {
                val list =
                    state.value.search.results.value
                        .orEmpty()
                        .mapNotNull { it.track }
                player.play(list, list.indexOfFirst { it.id == track.id })
            }
            page != null -> send(MusicEffect.OpenSong(page))
            else -> send(MusicEffect.Say("tools.music.noPreview", isError = true))
        }
    }
}
