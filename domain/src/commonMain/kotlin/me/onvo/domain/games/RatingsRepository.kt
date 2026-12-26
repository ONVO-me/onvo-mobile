package me.onvo.domain.games

import kotlinx.coroutines.flow.Flow
import me.onvo.core.error.AppError
import me.onvo.core.result.EmptyResult

/** The vote of this member. The average and the number of votes are part of the [Game]. */
interface RatingsRepository {
    /** The own vote and whether this member made the game. Null until the server said it. */
    fun observe(game: String): Flow<GameViewer?>

    /** Asks for the vote where no comments are loaded, which bring it along. */
    suspend fun load(game: String): EmptyResult<AppError>

    /**
     * 1 to 5, or null to take the vote back. The stars, the average and the bars change at once,
     * and go back when the server refuses. Creators can not rate their own game.
     *
     * Quick taps are sent as one. The result is the one of the last tap.
     */
    suspend fun rate(
        game: String,
        stars: Int?,
    ): EmptyResult<AppError>
}
