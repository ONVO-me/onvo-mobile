package me.onvo.feature.profile.page

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.domain.games.Game

/** The games of one person, with their pinned one first. */
data class ProfileGames(
    val shown: ImmutableList<Game> = persistentListOf(),
    /** Only the games that are loaded are counted. */
    val plays: Int = 0,
    val pinned: String? = null,
) {
    companion object {
        /** A search for a creator also finds games that only mention the name. */
        fun of(
            games: List<Game>,
            creator: String,
        ): ProfileGames {
            val own = games.filter { it.creator.equals(creator, ignoreCase = true) }
            val pinned = own.firstOrNull(Game::pinned)?.id
            return ProfileGames(
                shown = own.sortedByDescending { it.id == pinned }.toImmutableList(),
                plays = own.sumOf { it.plays ?: 0 },
                pinned = pinned,
            )
        }
    }
}
