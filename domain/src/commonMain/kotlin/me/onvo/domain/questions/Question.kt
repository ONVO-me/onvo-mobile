package me.onvo.domain.questions

import kotlin.time.Instant
import me.onvo.domain.games.GameRef
import me.onvo.domain.people.Author
import me.onvo.domain.posts.PostMedia

/**
 * A question to somebody, private until it is answered. Received questions wait for the viewer,
 * sent ones for the person in [person].
 */
data class Question(
    val id: String,
    val createdAt: Instant,
    val body: String? = null,
    /** The person who was asked, on a sent question. The person who asked, on a received one, or the guest. */
    val person: Author? = null,
    val isAnonymous: Boolean = true,
    val isSeen: Boolean = false,
    val isArchived: Boolean = false,
    /** Harmful content that stays covered until the reader asks for it. */
    val isFlagged: Boolean = false,
    /** Why it is covered, in a word of the API. */
    val flaggedReason: String? = null,
    /** A picture, a game, a film or a song. */
    val media: PostMedia? = null,
    /** The post it asks about. */
    val about: AboutPost? = null,
    /**
     * Stands for an anonymous sender who stays unknown, only to block them. Never show it. Old
     * questions have none.
     */
    val senderKey: String? = null,
    /** The viewer blocked the anonymous sender. */
    val isSenderBlocked: Boolean = false,
    /** On received anonymous questions. */
    val hint: SenderHint? = null,
    /** Only on questions the viewer sent. */
    val sent: SentStatus? = null,
    /** The post with the answer. Null until then. */
    val postId: String? = null,
) {
    data class AboutPost(
        val messageId: String,
        /** Null when the post is gone or closed to the viewer. */
        val postId: String?,
        val body: String?,
        val isAnonymous: Boolean,
        val author: Author?,
    )

    /** What a sender without a name looks like is up to the screen, so the guest is no person here. */
    val author: Author? get() = person?.takeUnless { it.isGuest }
    val game: GameRef? get() = (media as? PostMedia.Game)?.ref
    val isAnswered: Boolean get() = sent?.answered == true || postId != null
    val canBlockSender: Boolean get() = isAnonymous && senderKey != null

    companion object {
        /** The server refuses more. Composers stop much earlier. */
        const val MAX_LENGTH = 5000

        /** More than this is no longer a question. */
        const val COMPOSER_LENGTH = 500

        /** Longest public answer that the composer takes. */
        const val ANSWER_LENGTH = 1000
    }
}

/** What ONVO Plus tells about the sender of an anonymous question. Everybody else sees it locked. */
sealed interface SenderHint {
    data object Locked : SenderHint

    data class Revealed(
        /** The same for all questions of one sender. */
        val id: String?,
        val country: String?,
        val device: String?,
    ) : SenderHint
}

/** What happened to a question the viewer sent. */
data class SentStatus(
    val answered: Boolean,
    /** Null when it is locked: only ONVO Plus sees whether the question was read. */
    val delivery: Delivery?,
) {
    enum class Delivery { Sent, Delivered, Seen }
}

/** Roughly where an anonymous question was sent from. */
data class SenderLocation(
    val country: String?,
    val city: String?,
    val latitude: Double?,
    val longitude: Double?,
    /** False when the point is only the middle of the country. */
    val isPrecise: Boolean,
)
