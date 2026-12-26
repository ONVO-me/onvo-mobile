package me.onvo.domain.chats

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The chat somebody is looking at right now. A push about it only repeats what is on the screen,
 * so notifications skip it, and take the ones of this chat away when it opens.
 *
 * For the main thread, like the screens that call it.
 */
class ChatPresence {
    private val open = MutableStateFlow<ChatID?>(null)
    val current: StateFlow<ChatID?> = open.asStateFlow()

    /** How many pages show it. The new page of a chat can be there before the old one has gone. */
    private var pages = 0

    fun entered(chat: ChatID) {
        pages = if (open.value == chat) pages + 1 else 1
        open.value = chat
    }

    /** The next chat may have come first, so only the own mark goes. */
    fun left(chat: ChatID) {
        if (open.value != chat) return
        pages -= 1
        if (pages == 0) open.value = null
    }
}
