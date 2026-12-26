package me.onvo.feature.games.search

import androidx.lifecycle.viewModelScope
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import me.onvo.core.paging.PageSource
import me.onvo.core.state.Debouncer
import me.onvo.core.text.Strings
import me.onvo.core.text.trimmedTo
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameLimits
import me.onvo.domain.games.GameQuery
import me.onvo.domain.games.GameSearchHistory
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.games.LibraryRepository
import me.onvo.feature.games.state.GameExtras
import me.onvo.feature.games.state.GameList
import me.onvo.feature.games.state.GameListOrigin
import me.onvo.feature.games.state.GameView
import me.onvo.feature.games.state.on
import me.onvo.mvi.MviViewModel
import me.onvo.platform.network.NetworkStatus

/** Finds games in the Store or on a shelf while somebody types. */
class GameSearchViewModel(
    private val origin: GameListOrigin,
    private val games: GamesRepository,
    library: LibraryRepository,
    view: GameView,
    private val history: GameSearchHistory,
    network: NetworkStatus,
) : MviViewModel<GameSearchState, GameSearchIntent, Nothing>(GameSearchState(origin)) {
    private val list =
        GameList(viewModelScope, origin, present = view::of) { query -> source(query, library) }
    private val typing = Debouncer(viewModelScope, wait = 250.milliseconds)

    init {
        list.state
            .onEach { results ->
                update { copy(results = results, creators = creators(results.games, text)) }
            }.launchIn(viewModelScope)
        history.words.onEach { update { copy(recent = it) } }.launchIn(viewModelScope)
        network.isOnline.onEach { update { copy(isOnline = it) } }.launchIn(viewModelScope)
    }

    private fun source(
        query: GameQuery,
        library: LibraryRepository,
    ): PageSource<Game> = when (origin) {
        GameListOrigin.Store -> games.games(query)
        GameListOrigin.Saved -> library.saved(query)
        GameListOrigin.Played -> library.played(query)
    }

    override fun onIntent(intent: GameSearchIntent) {
        when (intent) {
            GameSearchIntent.Start -> start()
            is GameSearchIntent.Type -> type(intent.text)
            is GameSearchIntent.Submit -> submit(intent.text)
            GameSearchIntent.Opened -> history.remember(state.value.text)
            is GameSearchIntent.Forget -> history.forget(intent.word)
            GameSearchIntent.ForgetAll -> history.clear()
            GameSearchIntent.Refresh -> list.refresh()
            is GameSearchIntent.Results -> list.on(intent.intent)
        }
    }

    private fun start() {
        type("")
        list.wish(GameExtras())
    }

    private fun type(text: String) {
        val words = text.trimmedTo(GameLimits.search)
        update {
            copy(text = text, quick = quick(words), genres = genres(words), creators = creators(results.games, text))
        }
        typing.cancel()
        // The place for recent searches is there at once. The last results wait below it.
        if (words.isNotEmpty()) typing { search(words) }
    }

    private fun submit(text: String) {
        type(text)
        typing.cancel()
        val words = text.trimmedTo(GameLimits.search)
        if (words.isEmpty()) return
        history.remember(words)
        search(words)
    }

    private fun search(words: String) {
        list.change { it.copy(text = words) }
    }

    private fun quick(words: String): ImmutableList<Game> {
        if (words.isEmpty() || origin != GameListOrigin.Store) return persistentListOf()
        val store = games.store.value
        val language = Strings.language.value
        return (store.played + store.popular + store.topRated + store.featured)
            .distinctBy { it.id }
            .filter { it.text(language).title.contains(words, ignoreCase = true) || it.title.contains(words, ignoreCase = true) }
            .take(QUICK)
            .toImmutableList()
    }

    private fun genres(words: String): ImmutableList<GameCategory> {
        if (words.length < 2 || origin != GameListOrigin.Store) return persistentListOf()
        return GameCategory.entries
            .filter { Strings.text(it.titleKey).startsWith(words, ignoreCase = true) || it.wire.startsWith(words, ignoreCase = true) }
            .toImmutableList()
    }

    private fun creators(
        found: List<Game>,
        text: String,
    ): ImmutableList<Game> {
        val words = text.trimmedTo(GameLimits.search).removePrefix("@")
        if (words.length < 2) return persistentListOf()
        return found
            .filter {
                it.creator.contains(words, ignoreCase = true) ||
                    it.creatorProfile.displayName?.contains(words, ignoreCase = true) == true
            }.distinctBy { it.creatorProfile.id }
            .take(CREATORS)
            .toImmutableList()
    }

    private companion object {
        const val QUICK = 6
        const val CREATORS = 3
    }
}
