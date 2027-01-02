package me.onvo.domain.stories

import kotlin.time.Clock
import kotlin.time.Instant
import me.onvo.domain.games.GameRef
import me.onvo.domain.people.Author

/** A 9:16 story: a picture, or a shared game. */
data class Story(
    val id: String,
    val user: Author,
    /** Null when the story has no picture, or when the server put the guest avatar in its place. */
    val imageUrl: String? = null,
    /** Video attached to this story, if any. */
    val video: StoryVideo? = null,
    /** The game, invitation or room this story shares. */
    val game: GameRef? = null,
    val caption: String? = null,
    val createdAt: Instant = Instant.DISTANT_PAST,
    val expiresAt: Instant? = null,
    val seen: Boolean = false,
    val likes: Int = 0,
    val liked: Boolean = false,
    /** How many people saw it. The server sends it to everybody, show it to the author only. */
    val views: Int = 0,
) {
    fun hasEnded(now: Instant = Clock.System.now()): Boolean = expiresAt != null && expiresAt <= now

    fun with(like: Boolean): Story = if (like == liked) this else copy(liked = like, likes = (likes + if (like) 1 else -1).coerceAtLeast(0))
}

/** Stories that were shared together have the same time. Then the number decides. */
fun List<Story>.oldestFirst(): List<Story> = sortedWith(compareBy<Story> { it.createdAt }.thenBy { it.id.toLongOrNull() ?: Long.MAX_VALUE })
