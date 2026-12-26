package me.onvo.feature.studio.create

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.core.state.value
import me.onvo.domain.agents.AgentAccess
import me.onvo.domain.agents.AgentsRepository
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameID
import me.onvo.domain.games.GameQuery
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.mvi.MviViewModel

/** Whether an AI agent works for this account. */
sealed interface AgentStatus {
    data object None : AgentStatus

    data object Waiting : AgentStatus

    data class Connected(
        val count: Int,
    ) : AgentStatus

    companion object {
        fun of(
            connections: List<AgentAccess>,
            now: Instant,
        ): AgentStatus {
            val count = connections.count { it.isConnected(now) }
            return when {
                count > 0 -> Connected(count)
                connections.any { it.isPending(now) } -> Waiting
                else -> None
            }
        }
    }
}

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
    val agent: AgentStatus = AgentStatus.None,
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
    private val agents: AgentsRepository,
    private val session: SessionStore,
    private val clock: Clock = Clock.System,
) : MviViewModel<CreateState, CreateIntent, Nothing>(CreateState()) {
    private var shelf: Job? = null

    init {
        viewModelScope.launch {
            combine(session.state, agents.connections, ::Pair).collect { (session, connections) ->
                val isMember = session is SessionState.Member
                // Without an answer the row offers what it said before. The settings tell more.
                val status = connections.value?.let { AgentStatus.of(it, clock.now()) }
                update { copy(isMember = isMember, agent = if (isMember) status ?: agent else AgentStatus.None) }
            }
        }
    }

    override fun onIntent(intent: CreateIntent) {
        when (intent) {
            CreateIntent.Appear -> {
                if (state.value.shelf !is RemixShelf.Loaded) loadShelf()
                if (session.state.value is SessionState.Member) viewModelScope.launch { agents.load() }
            }
            CreateIntent.Refresh -> {
                if (state.value.isRefreshing) return
                update { copy(isRefreshing = true) }
                viewModelScope.launch {
                    val rows = launch { if (session.state.value is SessionState.Member) agents.load() }
                    joinAll(loadShelf(), rows)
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
