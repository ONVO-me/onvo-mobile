package me.onvo.domain.games

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.coroutines.flow.StateFlow
import me.onvo.core.error.AppError
import me.onvo.core.paging.PageSource
import me.onvo.core.result.EmptyResult

/** The shelves of a member: games they saved and games they played. */
interface LibraryRepository {
    /** Last saved first, unless the query sorts. */
    fun saved(query: GameQuery = GameQuery()): PageSource<Game>

    /** Last played first, unless the query sorts. */
    fun played(query: GameQuery = GameQuery()): PageSource<Game>

    /**
     * Changes [Game.saved] at once on every screen and takes it back when the server does not
     * accept it. Quick taps are sent as one.
     */
    suspend fun setSaved(
        game: Game,
        isSaved: Boolean,
    ): EmptyResult<AppError>

    /**
     * What this member changed since the sign-in, by game. An open shelf lets a game go when its
     * bookmark is taken away, and reads itself again when one is missing.
     */
    val savedChanges: StateFlow<ImmutableMap<String, Boolean>>

    /** Grows whenever the server has stored a change. */
    val storedChanges: StateFlow<Int>

    /** The games played since the start of the app, newest first. */
    val justPlayed: StateFlow<ImmutableList<String>>
}
