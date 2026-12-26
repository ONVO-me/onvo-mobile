package me.onvo.feature.chat.messages

import me.onvo.domain.chats.ChatLine

/** Decides above which message "New messages" stands. */
object UnreadMark {
    /**
     * The mark shows where somebody stopped reading, so it must not move while they read. It
     * moves on when news arrive for somebody who is not looking and has read everything before.
     *
     * @param current the line that has the mark now.
     * @param isOpening the chat is still loading. A saved copy can call messages unread that were
     *   read on another device, so the fresh answer decides alone.
     */
    fun next(
        current: String?,
        lines: List<ChatLine>,
        isReading: Boolean,
        isOpening: Boolean,
    ): String? {
        val first = lines.firstOrNull { it.isUnread }?.id
        return when {
            isOpening -> first
            isReading || first == null -> current
            lines.any { it.id == current && it.isUnread } -> current
            else -> first
        }
    }

    private val ChatLine.isUnread: Boolean get() = !isMine && !message.isSeen && !message.removed
}
