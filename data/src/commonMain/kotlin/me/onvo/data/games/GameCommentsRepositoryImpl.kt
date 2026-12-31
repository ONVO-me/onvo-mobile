package me.onvo.data.games

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import me.onvo.core.error.AppError
import me.onvo.core.result.EmptyResult
import me.onvo.data.api.Api
import me.onvo.domain.games.CommentDraft
import me.onvo.domain.games.CommentResult
import me.onvo.domain.games.GameCommentsRepository
import me.onvo.domain.games.GameDiscussion
import me.onvo.domain.people.Author

/** @param me the member who writes. */
class GameCommentsRepositoryImpl(
    private val api: Api,
    private val book: GameBook,
    private val scope: CoroutineScope,
    private val me: () -> Author?,
) : GameCommentsRepository {
    private val conversations = Conversations { GameConversation(it, api, book, scope, me) }

    override fun observe(game: String): StateFlow<GameDiscussion> = conversations[game].discussion.asStateFlow()

    override suspend fun refresh(game: String): EmptyResult<AppError> = conversations[game].refresh()

    override suspend fun loadMore(game: String): EmptyResult<AppError> = conversations[game].loadMore(null)

    override suspend fun openThread(
        game: String,
        comment: String,
    ): EmptyResult<AppError> = conversations[game].openThread(comment)

    override fun closeThread(
        game: String,
        comment: String,
    ) = conversations[game].closeThread(comment)

    override suspend fun loadMoreReplies(
        game: String,
        comment: String,
    ): EmptyResult<AppError> = conversations[game].loadMore(comment)

    override fun draft(game: String): StateFlow<CommentDraft> = conversations[game].draft.asStateFlow()

    override fun setDraft(
        game: String,
        draft: CommentDraft,
    ) = conversations[game].type(draft)

    override suspend fun send(game: String): CommentResult = conversations[game].send()

    override suspend fun setLiked(
        game: String,
        comment: String,
        isLiked: Boolean,
    ): EmptyResult<AppError> = conversations[game].setLiked(comment, isLiked)

    override suspend fun edit(
        game: String,
        comment: String,
        body: String,
    ): EmptyResult<AppError> = conversations[game].editComment(comment, body)

    override suspend fun delete(
        game: String,
        comment: String,
    ): EmptyResult<AppError> = conversations[game].delete(comment)

    override fun forget(
        game: String,
        comment: String,
    ) = conversations[game].drop(comment)

    /** The end of a login. What the last person saw and typed says nothing about the next one. */
    suspend fun clear() = conversations.all().forEach { it.clear() }

    /** Kept for the life of the app, because screens hold on to the flows. */
    private class Conversations(
        private val new: (String) -> GameConversation,
    ) {
        private val known = MutableStateFlow<Map<String, GameConversation>>(emptyMap())

        operator fun get(game: String): GameConversation {
            known.value[game]?.let { return it }
            val next = new(game)
            known.update { if (game in it) it else it + (game to next) }
            return known.value.getValue(game)
        }

        fun all(): Collection<GameConversation> = known.value.values
    }
}
