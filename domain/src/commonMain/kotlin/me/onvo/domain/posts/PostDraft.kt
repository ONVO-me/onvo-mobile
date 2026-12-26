package me.onvo.domain.posts

import me.onvo.domain.games.GameShare
import me.onvo.domain.media.MediaReference
import me.onvo.domain.media.UploadedFile

/** What a composer holds. A post carries one thing at most. */
sealed interface PostAttachment {
    /** A finished upload of the kind `MessageMedia` for posts, `ReplyMedia` for quotes and answers. */
    data class Photo(
        val file: UploadedFile,
        val isDrawing: Boolean = false,
    ) : PostAttachment

    data class Game(
        val share: GameShare,
    ) : PostAttachment

    /** A film, a show or a song. */
    data class Catalog(
        val reference: MediaReference,
    ) : PostAttachment
}

/** A new post. It needs text or an attachment. */
data class PostDraft(
    val body: String? = null,
    val attachment: PostAttachment? = null,
    /** Null lets the server find out what the post is about. */
    val category: Category? = null,
    val audience: PostAudience = PostAudience.Public,
) {
    val isEmpty: Boolean get() = body.isNullOrBlank() && attachment == null

    companion object {
        /** Longest text of a post, in UTF-16 units as the server counts them. */
        const val MAX_LENGTH = 5000
    }
}
