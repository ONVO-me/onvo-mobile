package me.onvo.play.session

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import me.onvo.play.json.utf8Count

/**
 * The door for messages from the page. It takes them from any thread, notes which page sent
 * them, and limits what a page can make the app remember before anything is parsed.
 */
internal class PageInbox {
    class Message(
        val text: String,
        /** The player touched the game right before this. */
        val gesture: Boolean,
        /** The page that sent it. */
        val page: Int,
        internal val bytes: Int,
    )

    private data class State(
        val page: Int = 0,
        val count: Int = 0,
        val bytes: Int = 0,
        val isFinished: Boolean = false,
    ) {
        fun fits(size: Int) = !isFinished && count < MaxWaiting && bytes + size <= MaxWaitingBytes
    }

    // Used as an atomic value, which common Kotlin has no stable type for.
    private val state = MutableStateFlow(State())

    /** Null when the message is refused. Every other one needs one [took]. */
    fun admit(
        text: String,
        gesture: Boolean,
    ): Message? {
        // A character is at least one byte, so most of what is too long is never counted.
        if (text.length > MaxMessageBytes) return null
        val size = text.utf8Count()
        if (size > MaxMessageBytes) return null
        val before = state.getAndUpdate { if (it.fits(size)) it.copy(count = it.count + 1, bytes = it.bytes + size) else it }
        return if (before.fits(size)) Message(text, gesture, before.page, size) else null
    }

    fun took(message: Message) = state.update { it.copy(count = it.count - 1, bytes = it.bytes - message.bytes) }

    /** Whatever arrived so far belongs to the page before. Returns the number of the next one. */
    fun startPage(): Int = state.updateAndGet { it.copy(page = it.page + 1) }.page

    fun finish() = state.update { it.copy(isFinished = true) }

    companion object {
        /**
         * The relay in the page answers for anything above 256 Ki characters. This is the most
         * UTF-8 bytes it can let through.
         */
        const val MaxMessageBytes = 3 * 256 * 1024
        const val MaxWaitingBytes = 4 * MaxMessageBytes
        const val MaxWaiting = 2048
    }
}
