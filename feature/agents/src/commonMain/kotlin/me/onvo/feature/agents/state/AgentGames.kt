package me.onvo.feature.agents.state

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import me.onvo.core.error.AppError
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.core.state.LoadState
import me.onvo.core.state.begin
import me.onvo.core.state.finish
import me.onvo.core.state.isLoading
import me.onvo.core.state.value

/** Just enough of a game to show and to choose it. */
@Immutable
data class AgentGame(
    val id: String,
    val title: String,
    val cover: String? = null,
    val isOnline: Boolean = false,
)

/** Where the names of games come from. */
interface AgentGameSource {
    /** The own projects, drafts included. */
    suspend fun projects(): AppResult<List<AgentGame>, AppError>

    /** Games of the Store. The ones that are gone are missing in the answer. */
    suspend fun cards(ids: Set<String>): AppResult<List<AgentGame>, AppError>
}

@Immutable
data class GamesState(
    val projects: LoadState<List<AgentGame>> = LoadState.Idle,
    val others: Map<String, AgentGame> = emptyMap(),
) {
    val ids: Set<String> get() = projects.value.orEmpty().mapTo(HashSet()) { it.id }

    fun project(id: String?): AgentGame? = projects.value?.firstOrNull { it.id == id }

    /** The ID while nothing better is known. */
    fun title(id: String): String = (project(id)?.title?.ifBlank { null } ?: others[id]?.title?.ifBlank { null }) ?: id

    fun cover(id: String): String? = project(id)?.cover ?: others[id]?.cover
}

/** Names and covers for the games that agents work on. */
class AgentGames(
    private val source: AgentGameSource,
) {
    private val current = MutableStateFlow(GamesState())
    val state: StateFlow<GamesState> = current.asStateFlow()
    private val asked = mutableSetOf<String>()

    suspend fun load() {
        if (current.value.projects.isLoading) return
        current.update { it.copy(projects = it.projects.begin()) }
        val answer = source.projects()
        current.update { it.copy(projects = it.projects.finish(answer)) }
    }

    /** Games that are not in the own list. Each one is asked for once. */
    suspend fun name(games: Collection<String>) {
        val missing = games.toSet() - current.value.ids - asked
        if (missing.isEmpty()) return
        asked += missing
        when (val answer = source.cards(missing)) {
            is AppResult.Success -> current.update { it.copy(others = it.others + answer.value.associateBy { game -> game.id }) }
            is AppResult.Failure -> asked -= missing
        }
    }

    /** A game in the Store. Null when it is not there. */
    suspend fun published(id: String): AppResult<AgentGame?, AppError> = when (val answer = source.cards(setOf(id))) {
        is AppResult.Success -> {
            val game = answer.value.firstOrNull { it.id == id }
            if (game != null) current.update { it.copy(others = it.others + (id to game)) }
            AppResult.Success(game)
        }
        is AppResult.Failure -> if (answer.error.status == 404) AppResult.Success(null) else answer
    }
}
