package me.onvo.shared.posts.card

import kotlin.time.Clock
import kotlin.time.Instant
import me.onvo.core.format.OnvoFormat
import me.onvo.core.text.Strings
import me.onvo.domain.people.Author
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostAudience
import me.onvo.domain.posts.PostMedia

/** A post for the ear: in the order of the screen, with full numbers. */
object PostSpeech {
    fun words(
        post: Post,
        language: String,
        now: Instant = Clock.System.now(),
    ): String {
        fun say(
            key: String,
            vararg values: Pair<String, Any?>,
        ) = Strings.text(key, language, values.toMap())

        fun count(
            key: String,
            value: Int,
        ) = if (value > 0) Strings.plural(key, value, language) else null

        val parts =
            buildList {
                if (post.isComment) post.replyTo?.let { add(say("feed.card.replyingTo", "name" to parentName(it, language))) }
                post.repostedBy?.let { add(say("post.repostedBy", "name" to it.name)) }
                post.question?.let {
                    add(say("feed.a11y.question", "name" to name(it.writer, language)))
                    add(it.body)
                    if (!post.isFlagged) add(attachment(it.media, language))
                }
                add(name(post.writer, language))
                if (post.createdAt != Instant.DISTANT_PAST) add(OnvoFormat.spoken(post.createdAt, now, language))
                if (!post.isPublic && !post.isComment) {
                    val audience = if (post.audience == PostAudience.Private) "compose.private" else "compose.followers"
                    add(say("feed.a11y.audience", "name" to say(audience)))
                }
                add(if (post.isFlagged) say("posts.flagged.title") else post.body)
                add(count("feed.thread.replies", post.counts.replies))
                add(count("feed.a11y.reposts", post.counts.reposts))
                add(count("feed.a11y.likes", post.counts.likes))
            }
        return parts.filterNot { it.isNullOrBlank() }.joinToString(". ")
    }

    fun quote(
        quote: Post.Quote,
        language: String,
    ): String {
        val text = quote.body?.takeIf { it.isNotBlank() } ?: Strings.text("feed.card.viewPost", language)
        return Strings.text("feed.a11y.quote", language, mapOf("name" to name(quote.writer, language))) + ". " + text
    }

    fun attachment(
        media: PostMedia?,
        language: String,
    ): String? {
        val (key, title) =
            when (media) {
                is PostMedia.Game -> "feed.a11y.game" to media.ref.title
                is PostMedia.Movie -> (if (media.isSeries) "feed.a11y.show" else "feed.a11y.movie") to media.title
                is PostMedia.Song -> "feed.a11y.song" to media.title
                else -> return null
            }
        return title?.let { Strings.text(key, language, mapOf("title" to it)) }
    }

    fun name(
        author: Author,
        language: String,
    ): String = if (author.isGuest) Strings.text("guest.name", language) else author.name

    /** Whom a comment answers. */
    fun parentName(
        parent: Post.ReplyTo,
        language: String,
    ): String = parent.username?.let { OnvoFormat.leftToRight("@$it") } ?: Strings.text("compose.anon", language)
}
