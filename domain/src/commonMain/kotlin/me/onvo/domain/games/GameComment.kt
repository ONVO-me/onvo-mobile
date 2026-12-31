package me.onvo.domain.games

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentSetOf
import me.onvo.core.error.AppError
import me.onvo.domain.people.Affiliation

/** A comment on a game, or a reply to one. There are only these two levels. */
data class GameComment(
    val id: String,
    val body: String,
    val username: String,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    val createdAt: Instant? = null,
    val mine: Boolean = false,
    val isEdited: Boolean = false,
    val replyCount: Int = 0,
    /** The author's rating of the game, not a rating of the comment. */
    val stars: Int? = null,
    val likes: Int = 0,
    val liked: Boolean = false,
    val membershipBadge: String? = null,
    val creatorBadge: String? = null,
    val badges: ImmutableList<String> = persistentListOf(),
    val isBusiness: Boolean = false,
    val affiliation: Affiliation? = null,
) {
    val name: String get() = displayName ?: "@$username"

    fun withLike(isOn: Boolean): GameComment =
        if (isOn == liked) this else copy(liked = isOn, likes = (likes + if (isOn) 1 else -1).coerceAtLeast(0))
}

/** How the person who is looking stands to a game. The card of the game does not say it. */
data class GameViewer(
    /** The viewer's own vote. */
    val rating: Int? = null,
    /** The viewer made this game, so they can pin it but not rate it. */
    val isCreator: Boolean = false,
)

/** Comments in the order of the server, as far as they are loaded. */
data class CommentList(
    val items: ImmutableList<GameComment> = persistentListOf(),
    /** The server has answered at least once. */
    val isLoaded: Boolean = false,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = false,
    /** Why the last request failed. What was there before stays. */
    val error: AppError? = null,
) {
    val isEmpty: Boolean get() = isLoaded && items.isEmpty()
}

/** The conversation below a game. The page and the full list of replies show the same one. */
data class GameDiscussion(
    val game: String,
    /** Comments on the game, newest first. */
    val comments: CommentList = CommentList(),
    /** Replies by the ID of their comment, oldest first. */
    val threads: ImmutableMap<String, CommentList> = persistentMapOf(),
    /** Threads that are shown. */
    val openThreads: ImmutableSet<String> = persistentSetOf(),
    /** The same as in [RatingsRepository.observe], without what only the card of the game says. Null until the first answer. */
    val viewer: GameViewer? = null,
) {
    /** The replies below a comment while they are shown. */
    fun thread(comment: String): CommentList? = if (comment in openThreads) threads[comment] ?: CommentList() else null

    /** The top comment that holds this one, as far as it is loaded. */
    fun topComment(id: String): GameComment? {
        comments.items.firstOrNull { it.id == id }?.let { return it }
        val parent = threads.entries.firstOrNull { (_, thread) -> thread.items.any { it.id == id } }?.key ?: return null
        return comments.items.firstOrNull { it.id == parent }
    }

    /** People to offer after an `@`: whoever takes part, newest first. */
    val participants: List<GameComment>
        get() = (comments.items + threads.values.flatMap { it.items }).filter { !it.mine }.distinctBy { it.username.lowercase() }
}
