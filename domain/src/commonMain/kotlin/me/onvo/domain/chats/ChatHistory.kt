package me.onvo.domain.chats

/**
 * The messages of one chat that are loaded, oldest first, without holes.
 *
 * Reading the newest page again must not throw away the older ones somebody scrolled to, and
 * must not keep old text on screen after an edit.
 */
data class ChatHistory(
    val messages: List<ChatMessage> = emptyList(),
    val cursor: String? = null,
    val hasMore: Boolean = false,
    val revision: String? = null,
) {
    /**
     * Takes the newest page. Null means that something in the older part may have changed: load
     * the pages below it, until [reaches] is true, and call [replacedWith].
     */
    fun refreshed(page: ChatPage): ChatHistory? {
        val oldest = page.items.lastOrNull()
        val overlap = oldest?.let { first -> messages.indexOfFirst { it.id == first.id } } ?: -1
        // All there is, or a gap that nobody can fill from here, or nothing older loaded.
        if (!page.hasMore || overlap <= 0) return replacedWith(listOf(page))
        if (page.revision != revision) return null
        return copy(messages = sorted(messages.take(overlap) + page.items.asReversed()))
    }

    /** The pages go back far enough to show everything that was loaded before. */
    fun reaches(pages: List<ChatPage>): Boolean {
        val oldest = messages.firstOrNull() ?: return true
        if (pages.lastOrNull()?.hasMore != true) return true
        return pages.any { page -> page.items.any { it.id == oldest.id } }
    }

    fun replacedWith(pages: List<ChatPage>): ChatHistory {
        val last = pages.lastOrNull() ?: return this
        return ChatHistory(
            messages = sorted(pages.asReversed().flatMap { it.items.asReversed() }),
            cursor = last.cursor,
            hasMore = last.hasMore && last.cursor != null,
            revision = pages.first().revision,
        )
    }

    /** Adds an older page. Null when the history changed while the page was on its way. */
    fun withOlder(
        page: ChatPage,
        askedAt: ChatHistory,
    ): ChatHistory? {
        if (askedAt.cursor != cursor || askedAt.revision != revision) return null
        if (page.revision != null && page.revision != revision) return null
        return copy(
            messages = sorted(page.items.asReversed() + messages),
            cursor = page.cursor,
            hasMore = page.hasMore && page.cursor != null,
        )
    }

    fun updated(message: ChatMessage): ChatHistory =
        if (messages.none { it.id == message.id }) this else copy(messages = messages.map { if (it.id == message.id) message else it })

    private companion object {
        /** By time and not by ID: imported conversations have newer IDs than their messages. The sort is stable. */
        fun sorted(messages: List<ChatMessage>): List<ChatMessage> = messages.distinctBy { it.id }.sortedBy { it.createdAt }
    }
}
