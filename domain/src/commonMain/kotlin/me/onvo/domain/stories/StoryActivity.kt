package me.onvo.domain.stories

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.domain.people.Author

/** A person who saw or liked the own story. */
data class StoryViewer(
    /** Null for a guest. */
    val user: Author?,
    val liked: Boolean,
    /** When it was seen, or liked in the list of likes. */
    val viewedAt: Instant,
) {
    val id: String get() = user?.id ?: "guest-${viewedAt.toEpochMilliseconds()}"
}

/** A comment below a story, with its answers. */
data class StoryComment(
    val id: String,
    /** The guest when the comment is anonymous. */
    val author: Author,
    val body: String,
    val createdAt: Instant = Instant.DISTANT_PAST,
    val likes: Int = 0,
    val liked: Boolean = false,
    val replies: ImmutableList<StoryComment> = persistentListOf(),
    val isAnonymous: Boolean = false,
    val canDelete: Boolean = false,
) {
    /** The comment after a tap on its heart or on the heart of one of its answers. */
    fun with(
        commentId: String,
        like: Boolean,
    ): StoryComment = when {
        id != commentId -> copy(replies = replies.map { it.with(commentId, like) }.toImmutableList())
        liked == like -> this
        else -> copy(liked = like, likes = (likes + if (like) 1 else -1).coerceAtLeast(0))
    }

    companion object {
        const val MAX_LENGTH = 1000
    }
}
