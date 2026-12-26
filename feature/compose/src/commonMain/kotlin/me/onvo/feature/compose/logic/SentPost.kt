package me.onvo.feature.compose.logic

import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import me.onvo.core.error.AppError
import me.onvo.core.error.status
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostMedia

/**
 * What a post looks like that was just sent, to find it among the newest posts of its author.
 *
 * A new post and a quote have no key that tells a second attempt from a second post. When the
 * answer gets lost, the app looks for the post before it sends anything again.
 */
class SentPost(
    private val author: String,
    private val content: SavedPost,
    private val sentAt: Instant,
) {
    fun find(posts: List<Post>): Post? = posts.firstOrNull(::matches)

    private fun matches(post: Post): Boolean = post.author?.id == author &&
        post.repostedBy == null &&
        !post.isComment &&
        post.quoteId == content.quote?.message &&
        post.body.orEmpty().trim() == content.text.trim() &&
        post.createdAt >= sentAt - TOLERANCE &&
        fits(post.media)

    private fun fits(media: PostMedia?): Boolean = when (val card = content.card) {
        null -> media == null
        is SavedCard.Picture -> media is PostMedia.Image || media is PostMedia.Drawing
        is SavedCard.Game -> media is PostMedia.Game && media.ref.id == card.game.id && media.ref.kind.wire == card.game.kind
        is SavedCard.Catalog -> (media is PostMedia.Movie && media.id == card.id) || (media is PostMedia.Song && media.id == card.id)
    }

    companion object {
        /** Clocks of phones and servers are never quite the same. */
        private val TOLERANCE = 20.seconds

        /**
         * The request left, but nobody knows what became of it. A server that says "unavailable"
         * has not begun with it.
         */
        fun mayHaveArrived(error: AppError): Boolean {
            val status = error.status ?: return true
            return status >= 500 && status != 503
        }
    }
}
