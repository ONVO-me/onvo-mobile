package me.onvo.domain.posts

import kotlin.time.Instant
import me.onvo.domain.games.GameRef
import me.onvo.domain.people.Author

/**
 * A post, an answer to a question, a comment or a quote. Feeds, threads and profiles all show it.
 *
 * [id] is the message: likes, reposts, saves, edits and deletes take it. [postId] is the thread
 * around it. A repost has the id of its original and names who reposted it in [repostedBy].
 */
data class Post(
    val id: String,
    val postId: String? = null,
    val parentId: String? = null,
    /** The quoted message. It stays when [quote] is gone, which then draws "no longer available". */
    val quoteId: String? = null,
    val body: String? = null,
    val media: PostMedia? = null,
    val isAnonymous: Boolean = false,
    /** A reply below a post. */
    val isComment: Boolean = false,
    val audience: PostAudience = PostAudience.Public,
    /** Harmful content that stays covered until the reader asks for it. */
    val isFlagged: Boolean = false,
    val flaggedReason: String? = null,
    val author: Author? = null,
    val repostedBy: Author? = null,
    val counts: Counts = Counts(),
    val viewer: Viewer = Viewer(),
    /** The question this post answers. */
    val question: Question? = null,
    val quote: Quote? = null,
    /** The parent of a comment in a list without the thread around it. */
    val replyTo: ReplyTo? = null,
    /** Tells one anonymous writer of a thread from another. Only the server decides who gets it: members of ONVO Plus. */
    val guestId: String? = null,
    val category: Category? = null,
    val createdAt: Instant = Instant.DISTANT_PAST,
    val lastActivityAt: Instant? = null,
) {
    data class Counts(
        val likes: Int = 0,
        val reposts: Int = 0,
        val replies: Int = 0,
        val bookmarks: Int = 0,
    )

    /** What the viewer did with it. */
    data class Viewer(
        val liked: Boolean = false,
        val bookmarked: Boolean = false,
        val reposted: Boolean = false,
    )

    data class Question(
        val id: String,
        val body: String? = null,
        val isAnonymous: Boolean = true,
        val author: Author? = null,
        val media: PostMedia? = null,
        val createdAt: Instant = Instant.DISTANT_PAST,
    ) {
        val writer: Author get() = visible(author, isAnonymous)
    }

    data class Quote(
        val id: String,
        /** Null when the quoted post is gone or closed to the viewer. */
        val postId: String? = null,
        val body: String? = null,
        val isAnonymous: Boolean = false,
        val author: Author? = null,
    ) {
        val writer: Author get() = visible(author, isAnonymous)
    }

    data class ReplyTo(
        val id: String,
        val username: String? = null,
        val body: String? = null,
    )

    /** The author, or the guest when the writer has to stay unknown. */
    val writer: Author get() = visible(author, isAnonymous)

    /** Nobody to visit, follow or block: an anonymous writer, or an account that is gone. */
    val isGuestAuthor: Boolean get() = writer.isGuest

    val isPublic: Boolean get() = audience == PostAudience.Public

    /** The server refuses reposts of comments and of posts for a smaller audience. */
    val canRepost: Boolean get() = isPublic && !isComment && postId != null

    /** The game, invitation or room on this post. */
    val game: GameRef? get() = (media as? PostMedia.Game)?.ref

    /** The quoted post was deleted, or this person may not read it. */
    val isQuoteGone: Boolean get() = quoteId != null && quote?.postId == null
}

private fun visible(
    author: Author?,
    isAnonymous: Boolean,
): Author = author?.takeUnless { isAnonymous || it.isGuest } ?: Author.Guest

/** Who can read a post. It is chosen when the post is written: the server can not change it later. */
enum class PostAudience(
    val wire: String,
) {
    Public("public"),
    Followers("followers"),
    Private("private"),
    ;

    companion object {
        /** An audience this build does not know counts as private. */
        fun of(wire: String?): PostAudience = if (wire == null) Public else entries.firstOrNull { it.wire == wire } ?: Private
    }
}
