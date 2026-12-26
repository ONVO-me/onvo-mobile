package me.onvo.domain.posts

import kotlin.time.Instant
import me.onvo.domain.people.Author

/** A person who liked a post. */
data class Liker(
    val user: Author,
    val likedAt: Instant? = null,
) {
    val id: String get() = user.id
}

/** A person who reposted or quoted a post. */
data class Reposter(
    val user: Author,
    val repostedAt: Instant? = null,
    val quote: Quote? = null,
) {
    data class Quote(
        val id: String,
        val body: String? = null,
    )

    /** One person can appear for a repost and again for every quote. */
    val id: String get() = quote?.let { "quote-${it.id}" } ?: "repost-${user.id}"
}

/** What a link to a post looks like elsewhere. */
data class LinkPreview(
    val id: String,
    val title: String,
    val summary: String? = null,
    val image: String? = null,
    val author: Author? = null,
    val createdAt: Instant? = null,
)

/** A tracked link to a public post. */
data class PostShareLink(
    val publicId: String,
    /** A whole address, or only a path when the server has no address for its files. */
    val url: String,
    /** Null until the server has drawn the picture. */
    val imageUrl: String? = null,
)

/** What led somebody to a post they opened. */
enum class ViewSource(
    val wire: String,
) {
    Share("share"),
    Direct("direct"),
}
