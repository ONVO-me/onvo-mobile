package me.onvo.feature.agents.state

import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.build.BuildRepository
import me.onvo.domain.games.GamesRepository

/** The names and covers of games from the project list and the Store. */
class RepositoryGames(
    private val build: BuildRepository,
    private val games: GamesRepository,
) : AgentGameSource {
    override suspend fun projects(): AppResult<List<AgentGame>, AppError> {
        val all = mutableListOf<AgentGame>()
        val source = build.projects()
        var cursor: String? = null
        // Somebody with more projects than this can still name one by its ID.
        repeat(MAX_PAGES) {
            when (val page = source.load(cursor)) {
                is AppResult.Failure -> return page
                is AppResult.Success -> {
                    page.value.items.mapTo(all) { AgentGame(it.id, it.title, it.cover, isOnline = it.listing.online) }
                    cursor = page.value.next ?: return AppResult.Success(all)
                }
            }
        }
        return AppResult.Success(all)
    }

    override suspend fun cards(ids: Set<String>): AppResult<List<AgentGame>, AppError> {
        val answer = games.loadCards(ids)
        val known = ids.mapNotNull(games::peek).filter { it.id !in games.unavailable.value }
        // What is known is good enough for a name. Only an empty answer is a failure.
        if (answer is AppResult.Failure && known.size < ids.size) return answer
        return AppResult.Success(known.map { AgentGame(it.id, it.title, it.cover, it.online) })
    }

    private companion object {
        const val MAX_PAGES = 5
    }
}
