package me.onvo.domain.chats

import me.onvo.domain.games.GameAddress

/** A pasted ONVO profile or post link at the end of a chat message. */
sealed interface PastedPage {
    data class Profile(
        val username: String,
    ) : PastedPage

    data class Post(
        val postId: String,
    ) : PastedPage

    /** Short display address without scheme, e.g. `onvo.me/alex` or `onvo.me/posts/42`. */
    fun address(site: String = GameAddress.SITE): String {
        val host = site.removePrefix("https://").removePrefix("http://").trimEnd('/')
        return when (this) {
            is Profile -> "$host/$username"
            is Post -> "$host/posts/$postId"
        }
    }

    data class Trailing(
        val page: PastedPage,
        val caption: String,
    )

    companion object {
        /**
         * Parses a trailing HTTPS URL at the end of a chat message using [parseUrl].
         * Strictly requires `https://` because chat text comes from strangers.
         */
        fun trailing(
            text: String,
            parseUrl: (String) -> PastedPage?,
        ): Trailing? {
            val trimmed = text.trim()
            val last = trimmed.takeLastWhile { !it.isWhitespace() }
            if (!last.startsWith("https://", ignoreCase = true)) return null
            val page = parseUrl(last) ?: return null
            return Trailing(page, trimmed.dropLast(last.length).trim())
        }
    }
}
