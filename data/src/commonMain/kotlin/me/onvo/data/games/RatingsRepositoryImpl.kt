package me.onvo.data.games

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.serialization.json.JsonNull
import me.onvo.core.error.AppError
import me.onvo.core.error.isForbidden
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.map
import me.onvo.data.api.Api
import me.onvo.data.api.ApiRequest
import me.onvo.data.api.JsonRow
import me.onvo.data.api.jsonBody
import me.onvo.domain.games.GameID
import me.onvo.domain.games.GameLimits
import me.onvo.domain.games.GameViewer
import me.onvo.domain.games.RatingsRepository

/** @param me the ID of the member, or null for a guest. */
class RatingsRepositoryImpl(
    private val api: Api,
    private val book: GameBook,
    scope: CoroutineScope,
    private val me: Flow<String?>,
) : RatingsRepository {
    private val changes =
        SettledChanges<String, Vote>(
            scope = scope,
            // Taking a vote back needs a null that the server can see.
            send = { game, vote -> api.put("games/$game/rating", jsonBody("stars" to (vote.stars ?: JsonNull))) },
            show = { game, vote -> show(game, vote.stars) },
            settled = { game, refusal ->
                book.settle(game, GameBook.Field.Votes)
                // The server knows better who made this game.
                if (refusal?.isForbidden == true) book.editViewer(game) { it.copy(isCreator = true) }
            },
        )

    /** "No vote" is a value of its own here. */
    private data class Vote(
        val stars: Int?,
    )

    override fun observe(game: String): Flow<GameViewer?> = combine(book.pages, me) { pages, me ->
        val viewer = pages.viewers[game]
        val isOwn = me != null && pages.games[game]?.creatorProfile?.id == me
        when {
            me == null -> null
            isOwn -> (viewer ?: GameViewer()).copy(isCreator = true)
            else -> viewer
        }
    }.distinctUntilChanged()

    override suspend fun load(game: String): EmptyResult<AppError> {
        // There are no votes behind a private link.
        if (GameID.isLink(game)) return AppResult.success(Unit)
        val since = book.now()
        val answer = api.load(ApiRequest.get("games/$game/comments", "limit" to 1)) { it.gameViewer() }
        return answer.map { book.takeViewer(game, it, since) }
    }

    override suspend fun rate(
        game: String,
        stars: Int?,
    ): EmptyResult<AppError> {
        if (stars != null && stars !in GameLimits.stars) return AppResult.failure(AppError.Validation.Required("stars"))
        return changes.set(game, Vote(stars), confirmed = { Vote(book.viewer(game)?.rating) })
    }

    private fun show(
        game: String,
        stars: Int?,
    ) {
        val before = book.viewer(game)?.rating
        book.edit(game, GameBook.Field.Votes) { it.replaceVote(before, stars) }
        book.editViewer(game) { it.copy(rating = stars) }
    }

    /** The end of a login. */
    suspend fun clear() = changes.clear()
}

/** Every page of comments also says who is looking. */
internal fun JsonRow.gameViewer(): GameViewer =
    GameViewer(rating = int("my_rating")?.takeIf { it in GameLimits.stars }, isCreator = flag("owner", or = false))
