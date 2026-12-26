package me.onvo.feature.games.state

import androidx.compose.runtime.Immutable
import me.onvo.domain.games.Game

/** Wishes that the server can not filter by. They sort out the rows that were loaded. */
@Immutable
data class GameExtras(
    /** For a group of this size. Null for any number of people. */
    val group: Int? = null,
    /** Somebody without an account can join. */
    val guests: Boolean = false,
) {
    val isActive: Boolean get() = group != null || guests

    fun matches(game: Game): Boolean = (group == null || (game.isMultiplayer && game.capacity >= group)) && (!guests || game.allowsGuests)

    companion object {
        val groups = listOf(2, 4, 8)
    }
}
