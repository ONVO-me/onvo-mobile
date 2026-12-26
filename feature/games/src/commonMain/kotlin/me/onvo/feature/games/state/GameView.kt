package me.onvo.feature.games.state

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import me.onvo.domain.games.Game
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.people.FollowsRepository

/**
 * Games as this person sees them: with every save and new number, without games that are gone and
 * without those of people they blocked. The server does not leave these out.
 */
class GameView(
    private val games: GamesRepository,
    private val follows: FollowsRepository,
) {
    fun of(rows: List<Game>): Flow<ImmutableList<Game>> =
        combine(games.observeAll(rows), games.unavailable, follows.relationships) { now, gone, people ->
            now.filter { it.id !in gone && !people.isBlocked(it.creatorProfile.id) }.toImmutableList()
        }

    suspend fun loadBlocked() = follows.loadBlocked()
}
