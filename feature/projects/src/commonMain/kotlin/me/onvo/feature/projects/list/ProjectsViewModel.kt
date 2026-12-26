package me.onvo.feature.projects.list

import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.onvo.domain.build.ProjectBoard
import me.onvo.domain.build.ProjectBoardState
import me.onvo.domain.games.Game
import me.onvo.mvi.MviViewModel

/** The games of a creator. The list itself lives in [ProjectBoard], which the project pages share. */
class ProjectsViewModel(
    private val board: ProjectBoard,
    /** The Store cards of these games, as far as they can be loaded. */
    private val cards: suspend (ids: List<String>) -> List<Game>,
    private val isOnline: StateFlow<Boolean>,
) : MviViewModel<ProjectsState, ProjectsIntent, ProjectsEffect>(ProjectsState(board.state.value, isOnline = isOnline.value)) {
    init {
        viewModelScope.launch { board.state.collect { update { copy(board = it) } } }
        viewModelScope.launch { isOnline.collect { update { copy(isOnline = it) } } }
        viewModelScope.launch { isOnline.drop(1).collect { if (it) board.refresh() } }
        viewModelScope.launch {
            // Without a connection the banner says it already.
            board.state.map { it.refreshError != null }.distinctUntilChanged().collect { hasFailed ->
                if (hasFailed && isOnline.value) send(ProjectsEffect.RefreshFailed)
            }
        }
        viewModelScope.launch {
            board.state
                .map { it.published }
                .distinctUntilChanged()
                .collectLatest(::readNumbers)
        }
    }

    override fun onIntent(intent: ProjectsIntent) {
        when (intent) {
            ProjectsIntent.Load -> viewModelScope.launch { board.load() }
            ProjectsIntent.Refresh ->
                viewModelScope.launch {
                    update { copy(isRefreshing = true) }
                    board.refresh()
                    update { copy(isRefreshing = false) }
                    readNumbers(board.state.value.published)
                }
            is ProjectsIntent.Search -> update { copy(search = intent.text) }
            // Ways to other screens, which the root takes.
            else -> Unit
        }
    }

    private val ProjectBoardState.published: List<String>
        get() = projects.filter { it.live != null }.map { it.id }.sorted()

    private suspend fun readNumbers(ids: List<String>) {
        if (ids.isEmpty() || !isOnline.value) return
        val found = cards(ids).associate { it.id to ProjectNumbers(it.plays, if (it.ratingCount > 0) it.ratingAverage else null) }
        update { copy(numbers = (numbers + found).toImmutableMap()) }
    }
}
