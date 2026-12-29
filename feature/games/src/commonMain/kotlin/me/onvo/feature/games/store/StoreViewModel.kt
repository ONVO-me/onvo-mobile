package me.onvo.feature.games.store

import androidx.lifecycle.viewModelScope
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.games.StoreSections
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.play.PlayStage
import me.onvo.domain.session.SessionGeneration
import me.onvo.feature.games.state.GameList
import me.onvo.feature.games.state.GameListOrigin
import me.onvo.feature.games.state.GameView
import me.onvo.feature.games.state.on
import me.onvo.mvi.MviViewModel
import me.onvo.platform.network.NetworkStatus

/** The shop window: what is new, who is playing, what to go on with, what is best, and every game. */
class StoreViewModel(
    private val games: GamesRepository,
    private val view: GameView,
    private val play: PlayCenter,
    private val network: NetworkStatus,
    clock: Clock = Clock.System,
) : MviViewModel<StoreState, StoreIntent, Nothing>(StoreState()) {
    private val grid = GameList(viewModelScope, GameListOrigin.Store, clock = clock, present = view::of, source = games::games)

    init {
        grid.state.onEach { update { copy(grid = it) } }.launchIn(viewModelScope)
        shelves().onEach(::show).launchIn(viewModelScope)
        network.isOnline.onEach { update { copy(isOnline = it) } }.launchIn(viewModelScope)
        network.isOnline
            .drop(1)
            .filter { it }
            .onEach { refresh() }
            .launchIn(viewModelScope)
        // A guest signed in: bookmarks and the games to go on with are known now.
        SessionGeneration.state
            .drop(1)
            .onEach { refresh() }
            .launchIn(viewModelScope)
    }

    /** Runs while the Store is in front of the person, and keeps it fresh. */
    suspend fun watch() = coroutineScope {
        play.warmUp()
        launch { grid.open().join() }
        launch { view.loadBlocked() }
        launch {
            games.loadStore()
            prefetchPlayed()
        }
        while (true) {
            delay(NUMBERS_EVERY)
            if (network.isOnline.value && play.stage.value != PlayStage.FullScreen) grid.update()
        }
    }

    override fun onIntent(intent: StoreIntent) {
        when (intent) {
            StoreIntent.Refresh -> pull()
            is StoreIntent.Settle -> play.prefetch(intent.game.id)
            is StoreIntent.Grid -> grid.on(intent.intent)
        }
    }

    private fun pull() {
        if (state.value.isRefreshing) return
        update { copy(isRefreshing = true) }
        viewModelScope.launch {
            try {
                refresh()
            } finally {
                update { copy(isRefreshing = false) }
            }
        }
    }

    private suspend fun refresh() = coroutineScope {
        listOf(
            async { grid.refresh().join() },
            async { games.loadStore(isForced = true) },
            async { view.loadBlocked() },
        ).awaitAll()
    }

    /** What somebody played last (or the hero featured game for new players) is what they most likely play next. */
    private fun prefetchPlayed() {
        val store = games.store.value
        val candidate = store.played.firstOrNull() ?: store.featured.firstOrNull()
        candidate?.let { play.prefetch(it.id) }
    }

    private fun show(shelves: Shelves) = update {
        copy(
            featured = shelves.featured,
            played = shelves.played,
            popular = shelves.popular,
            topRated = shelves.topRated,
            genres = genreTiles(shelves.topRated + shelves.popular + shelves.featured + grid.games),
            isLoadingShelves = !shelves.isLoaded,
        )
    }

    private class Shelves(
        val featured: ImmutableList<Game>,
        val played: ImmutableList<Game>,
        val popular: ImmutableList<Game>,
        val topRated: ImmutableList<Game>,
        val isLoaded: Boolean,
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun shelves(): Flow<Shelves> = games.store.flatMapLatest { store ->
        combine(
            view.of(store.featured),
            view.of(store.played.take(MOST)),
            view.of(store.popular.take(MOST)),
            view.of(store.topRated),
        ) { featured, played, popular, topRated ->
            Shelves(
                featured = featured,
                played = played,
                popular = popular.takeIf { it.size >= FEWEST } ?: NONE,
                topRated = topRated.takeIf { it.size >= StoreSections.FEWEST_RATED } ?: NONE,
                isLoaded = store.isLoaded || !store.isEmpty,
            )
        }
    }

    companion object {
        private val NUMBERS_EVERY = 30.seconds
        private const val MOST = 10
        private const val FEWEST = 3
        private val NONE = emptyList<Game>().toImmutableList()

        /**
         * Genres with art of their own, in the usual order. The best games come first in [known]. With
         * fewer than three genres the row of chips says enough.
         */
        fun genreTiles(known: List<Game>): ImmutableList<GenreTile> {
            val byGenre = known.filter { it.cover != null }.distinctBy { it.id }.groupBy { it.category }
            val tiles = GameCategory.entries.mapNotNull { genre -> byGenre[genre]?.let { GenreTile(genre, it.first()) } }
            return (if (tiles.size < FEWEST) emptyList() else tiles).toImmutableList()
        }
    }
}
