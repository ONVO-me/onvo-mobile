package me.onvo.feature.compose.logic

import androidx.compose.runtime.Immutable
import me.onvo.domain.posts.PostDraft

/** How much text a post takes. Lengths are counted like the server does it, in UTF-16 units. */
object PostLength {
    /** The same as on the web. The server would take more, but a feed of essays is no feed. */
    const val POST = 1000

    /** Older texts can be longer than a new post may be, so editing allows what the server does. */
    const val EDIT = PostDraft.MAX_LENGTH

    /** The counter stays away until it matters. */
    const val WARNS_AT = 120

    fun space(
        text: String,
        limit: Int = POST,
    ): PostSpace {
        val left = limit - text.trim().length
        return when {
            left < 0 -> PostSpace.Over(-left)
            left <= WARNS_AT -> PostSpace.Left(left)
            else -> PostSpace.Plenty
        }
    }
}

@Immutable
sealed interface PostSpace {
    data object Plenty : PostSpace

    data class Left(
        val count: Int,
    ) : PostSpace

    /** Nothing is cut: the person sees what to shorten. */
    data class Over(
        val count: Int,
    ) : PostSpace
}
