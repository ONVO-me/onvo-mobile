package me.onvo.feature.games.replies

import androidx.compose.runtime.Immutable
import me.onvo.core.error.AppError
import me.onvo.core.error.isNotFound
import me.onvo.domain.games.GameDiscussion
import me.onvo.domain.games.GameID

/** Everything people wrote about a game. */
@Immutable
data class GameRepliesState(
    val game: String,
    val replies: RepliesState = RepliesState(GameDiscussion(game)),
    val title: String? = null,
    val replyCount: Int = 0,
    val isRefreshing: Boolean = false,
    val isOnline: Boolean = true,
    /** The comment that a link or a notification is about. The list scrolls there once. */
    val target: String? = null,
    /** Lights up for a moment. */
    val highlighted: String? = null,
) {
    /** Why there is nothing to show. */
    val error: AppError? get() = replies.discussion.comments.run { if (items.isEmpty() && !isLoaded) error else null }

    /** Links have no conversation, and a game that is gone takes no more words. */
    val canWrite: Boolean get() = !GameID.isLink(game) && error?.isNotFound != true
}

sealed interface GameRepliesIntent {
    data class Replies(
        val intent: RepliesIntent,
    ) : GameRepliesIntent

    data object Refresh : GameRepliesIntent

    /** The list is where [GameRepliesState.target] asked it to go. */
    data object Arrived : GameRepliesIntent
}
