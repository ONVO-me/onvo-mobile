package me.onvo.feature.games.genre

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameQuery
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.session.SessionGeneration
import me.onvo.feature.games.state.GameList
import me.onvo.feature.games.state.GameListIntent
import me.onvo.feature.games.state.GameListOrigin
import me.onvo.feature.games.state.GameListState
import me.onvo.feature.games.state.GameView
import me.onvo.feature.games.state.on
import me.onvo.mvi.MviViewModel
import me.onvo.platform.network.NetworkStatus

@Immutable
data class GenreState(
    val genre: GameCategory,
    val list: GameListState = GameListState(base = GameQuery(category = genre)),
    val isRefreshing: Boolean = false,
    val isOnline: Boolean = true,
)

sealed interface GenreIntent {
    data object Refresh : GenreIntent

    data class Results(
        val intent: GameListIntent,
    ) : GenreIntent
}

/** All games of one genre. */
class GenreViewModel(
    genre: GameCategory,
    games: GamesRepository,
    view: GameView,
    private val network: NetworkStatus,
    clock: Clock = Clock.System,
) : MviViewModel<GenreState, GenreIntent, Nothing>(GenreState(genre)) {
    private val list =
        GameList(viewModelScope, GameListOrigin.Store, GameQuery(category = genre), clock, present = view::of, source = games::games)

    init {
        list.state.onEach { update { copy(list = it) } }.launchIn(viewModelScope)
        network.isOnline.onEach { update { copy(isOnline = it) } }.launchIn(viewModelScope)
        network.isOnline
            .drop(1)
            .filter { it }
            .onEach { list.refresh() }
            .launchIn(viewModelScope)
        SessionGeneration.state
            .drop(1)
            .onEach { list.refresh() }
            .launchIn(viewModelScope)
    }

    suspend fun watch() {
        list.open().join()
        while (true) {
            delay(NUMBERS_EVERY)
            if (network.isOnline.value) list.update()
        }
    }

    override fun onIntent(intent: GenreIntent) {
        when (intent) {
            GenreIntent.Refresh -> refresh()
            is GenreIntent.Results -> list.on(intent.intent)
        }
    }

    private fun refresh() {
        update { copy(isRefreshing = true) }
        viewModelScope.launch {
            list.refresh().join()
            update { copy(isRefreshing = false) }
        }
    }

    private companion object {
        val NUMBERS_EVERY = 30.seconds
    }
}
