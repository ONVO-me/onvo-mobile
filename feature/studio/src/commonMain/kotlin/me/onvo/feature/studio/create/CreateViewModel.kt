package me.onvo.feature.studio.create

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameID
import me.onvo.domain.games.GameQuery
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.mvi.MviViewModel

/** Popular games of the Store to start an idea from. */
sealed interface RemixShelf {
    data object Loading : RemixShelf

    data class Loaded(
        val games: ImmutableList<Game>,
    ) : RemixShelf

    /** The page works without it. */
    data object Hidden : RemixShelf
}

@Immutable
data class CreateState(
    val shelf: RemixShelf = RemixShelf.Loading,
    val isMember: Boolean = false,
    val isRefreshing: Boolean = false,
)

sealed interface CreateIntent {
    /** The page is in front, for the first time or again. */
    data object Appear : CreateIntent

    data object Refresh : CreateIntent
}

/** What stands around the idea on the Create page. */
class CreateViewModel(
    private val games: GamesRepository,
    private val session: SessionStore,
) : MviViewModel<CreateState, CreateIntent, Nothing>(CreateState()) {
    private var shelf: Job? = null

    init {
        viewModelScope.launch {
            session.state.collect { sessionState ->
                update { copy(isMember = sessionState is SessionState.Member) }
            }
        }
    }

    override fun onIntent(intent: CreateIntent) {
        when (intent) {
            CreateIntent.Appear -> if (state.value.shelf !is RemixShelf.Loaded) loadShelf()
            CreateIntent.Refresh -> {
                if (state.value.isRefreshing) return
                update { copy(isRefreshing = true) }
                viewModelScope.launch {
                    loadShelf().join()
                    update { copy(isRefreshing = false) }
                }
            }
        }
    }

    private fun loadShelf(): Job {
        shelf?.takeIf { it.isActive }?.let { return it }
        return viewModelScope
            .launch {
                val page = games.games(GameQuery(sort = GameQuery.Sort.Popular)).load(null)
                update {
                    when (page) {
                        is AppResult.Success -> {
                            val found =
                                page.value.items
                                    .filter { !GameID.isLink(it.id) }
                                    .take(SHOWN)
                                    .toImmutableList()
                            copy(shelf = if (found.isEmpty()) RemixShelf.Hidden else RemixShelf.Loaded(found))
                        }
                        // An older shelf stays.
                        is AppResult.Failure -> if (shelf is RemixShelf.Loaded) this else copy(shelf = RemixShelf.Hidden)
                    }
                }
            }.also { shelf = it }
    }

    private companion object {
        const val SHOWN = 12
    }
}
