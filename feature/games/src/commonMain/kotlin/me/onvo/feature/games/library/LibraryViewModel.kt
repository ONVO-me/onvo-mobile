package me.onvo.feature.games.library

import androidx.lifecycle.viewModelScope
import kotlin.time.Clock
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.domain.games.Game
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.games.LibraryRepository
import me.onvo.domain.session.SessionGeneration
import me.onvo.feature.games.state.GameList
import me.onvo.feature.games.state.GameListOrigin
import me.onvo.feature.games.state.GameView
import me.onvo.feature.games.state.on
import me.onvo.feature.games.state.saveFailure
import me.onvo.mvi.MviViewModel
import me.onvo.navigation.AppLink.LibraryShelf
import me.onvo.platform.network.NetworkStatus

/** The two shelves of a member: saved games and recently played ones. */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    private val library: LibraryRepository,
    private val games: GamesRepository,
    private val view: GameView,
    network: NetworkStatus,
    clock: Clock = Clock.System,
) : MviViewModel<LibraryState, LibraryIntent, LibraryEffect>(LibraryState()) {
    private val saved =
        GameList(viewModelScope, GameListOrigin.Saved, clock = clock, present = view::of, source = library::saved)
    private val played =
        GameList(viewModelScope, GameListOrigin.Played, clock = clock, present = view::of, source = library::played)

    private var knownPlays = library.justPlayed.value

    /** The shelf the person looks at. Null while something else is on screen. */
    private var watched: LibraryShelf? = null

    init {
        saved.state.onEach { update { copy(saved = it) } }.launchIn(viewModelScope)
        played.state.onEach { update { copy(played = it) } }.launchIn(viewModelScope)
        games.store
            .map { it.featured }
            .distinctUntilChanged()
            .flatMapLatest(view::of)
            .onEach { update { copy(suggestions = it.filterNot(Game::isSaved).take(SUGGESTIONS).toImmutableList()) } }
            .launchIn(viewModelScope)
        followBookmarks()
        network.isOnline.onEach { update { copy(isOnline = it) } }.launchIn(viewModelScope)
        network.isOnline
            .drop(1)
            .filter { it }
            .onEach { watched?.let { shelf -> list(shelf).refresh() } }
            .launchIn(viewModelScope)
        SessionGeneration.state
            .drop(1)
            .onEach {
                knownPlays = library.justPlayed.value
                watched?.let { shelf -> list(shelf).refresh() }
            }.launchIn(viewModelScope)
    }

    private fun list(shelf: LibraryShelf): GameList = if (shelf == LibraryShelf.Saved) saved else played

    private fun followBookmarks() {
        // The rows too: an answer from before a removal may bring a row back.
        combine(
            library.savedChanges,
            saved.state
                // An answer without rows changes nothing but this one value.
                .map { state -> state.rows.items.map { it.id } to state.rows.isEmpty }
                .distinctUntilChanged(),
        ) { changes, _ -> changes }
            .onEach { changes ->
                val left = saved.follow(changes)
                // A page of a game on top says itself what happened to the bookmark.
                if (watched == LibraryShelf.Saved) left.lastOrNull()?.let { send(LibraryEffect.Removed(it)) }
                if (saved.state.value.rows.isEmpty) suggest()
            }.launchIn(viewModelScope)
        library.storedChanges
            .drop(1)
            .onEach { if (saved.misses(library.savedChanges.value)) saved.refresh() }
            .launchIn(viewModelScope)
    }

    private fun suggest() {
        viewModelScope.launch { games.loadStore() }
    }

    /** Runs while this shelf is in front of a member. */
    suspend fun watch(shelf: LibraryShelf): Nothing = coroutineScope {
        watched = shelf
        launch { view.loadBlocked() }
        launch { open(shelf) }
        try {
            awaitCancellation()
        } finally {
            watched = null
        }
    }

    private suspend fun open(shelf: LibraryShelf) {
        val plays = library.justPlayed.value
        if (shelf == LibraryShelf.Played && plays != knownPlays) {
            played.refresh().join()
            knownPlays = plays
        } else {
            list(shelf).open().join()
        }
    }

    override fun onIntent(intent: LibraryIntent) {
        when (intent) {
            is LibraryIntent.Refresh -> refresh(intent.shelf)
            is LibraryIntent.Remove -> setSaved(intent.game, false)
            is LibraryIntent.Restore -> setSaved(intent.game, true)
            is LibraryIntent.List -> list(intent.shelf).on(intent.intent)
        }
    }

    private fun refresh(shelf: LibraryShelf) {
        update { copy(isRefreshing = true) }
        viewModelScope.launch {
            list(shelf).refresh().join()
            update { copy(isRefreshing = false) }
        }
    }

    private fun setSaved(
        game: Game,
        isSaved: Boolean,
    ) {
        viewModelScope.launch {
            val answer = library.setSaved(game, isSaved)
            if (answer is AppResult.Failure) send(LibraryEffect.Failed(saveFailure(answer.error)))
        }
    }

    private companion object {
        const val SUGGESTIONS = 3
    }
}
