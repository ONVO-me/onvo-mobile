package me.onvo.play.session

import kotlinx.coroutines.channels.Channel
import me.onvo.play.json.utf8Count

/**
 * Messages for the page. While the page sleeps or falls behind, it keeps what the game needs to
 * catch up: the newest of everything that replaces itself, and the rest in order up to a limit.
 *
 * It has one reader and belongs to the thread of its session.
 */
internal class PageOutbox {
    sealed interface Kind {
        /** The world of the game. */
        data object View : Kind

        /** Viewport, sound, camera direction or graphics. */
        data class Setting(
            val name: String,
        ) : Kind

        /** An event or a data notice from the room. Each one counts. */
        data object News : Kind

        /** The answer to a command. The page only has a few open, and waits for them. */
        data object Answer : Kind

        /** A signal or a sync of one sender. Only the newest matters. */
        data class Motion(
            val from: String,
            val name: String?,
        ) : Kind

        data object Focus : Kind

        val replacesItself: Boolean get() = this != News && this != Answer

        /**
         * The order after a pause: the state first, then what happened, then where everybody is,
         * and only then does the game take up play again.
         */
        val rank: Int
            get() =
                when (this) {
                    View -> 0
                    is Setting -> 1
                    News, Answer -> 2
                    is Motion -> 3
                    Focus -> 4
                }

        val isFromRoom: Boolean get() = this == News || this is Motion
    }

    private class Entry(
        val kind: Kind,
        val text: String,
        val bytes: Int,
    )

    private var entries = ArrayDeque<Entry>()
    private var bytes = 0
    private var isSuspended = false

    /** The page is awake, but took nothing for so long that it gets the newest state instead of every step. */
    private var isBehind = false
    private var isFinished = false
    private val news = Channel<Unit>(Channel.CONFLATED)

    fun add(
        kind: Kind,
        text: String,
    ) {
        if (isFinished) return
        val isHeld = isSuspended || isBehind
        if (isHeld && kind.replacesItself) removeAll { it.kind == kind }
        val entry = Entry(kind, text, text.utf8Count())
        entries.addLast(entry)
        bytes += entry.bytes
        if (isHeld) {
            trim()
        } else if (entries.size > MaxWaiting || bytes > MaxWaitingBytes) {
            isBehind = true
            condense()
            trim()
        }
        news.trySend(Unit)
    }

    fun setSuspended(suspended: Boolean) {
        if (suspended == isSuspended) return
        isSuspended = suspended
        if (suspended) {
            condense()
            trim()
        } else {
            sort()
            news.trySend(Unit)
        }
    }

    /** Everything that waits for the page, at least one message. Null after [finish]. */
    suspend fun take(): List<String>? {
        if (!waitForMessages()) return null
        return entries.map { it.text }.also { clear() }
    }

    private suspend fun waitForMessages(): Boolean {
        while (!isFinished) {
            if (!isSuspended && entries.isNotEmpty()) {
                if (isBehind) {
                    isBehind = false
                    sort()
                }
                return true
            }
            news.receive()
        }
        return false
    }

    /**
     * A sleeping page never needs to hear what happened in a room that is gone. A page that is
     * awake gets everything in order, as in the browser.
     */
    fun forgetRoom() {
        if (isSuspended || isBehind) removeAll { it.kind.isFromRoom }
    }

    /** Nothing that was meant for one page may reach the next. */
    fun clear() {
        entries.clear()
        bytes = 0
        isBehind = false
    }

    fun finish() {
        isFinished = true
        clear()
        news.trySend(Unit)
    }

    private fun removeAll(isGone: (Entry) -> Boolean) {
        entries.removeAll { entry -> isGone(entry).also { if (it) bytes -= entry.bytes } }
    }

    private fun condense() {
        val seen = mutableSetOf<Kind>()
        // From the newest to the oldest, so that the newest of each kind stays.
        val stale = entries.asReversed().filter { it.kind.replacesItself && !seen.add(it.kind) }.toSet()
        if (stale.isNotEmpty()) removeAll { it in stale }
    }

    private fun sort() {
        entries = ArrayDeque(entries.sortedBy { it.kind.rank })
    }

    /**
     * The oldest goes first. The view has the result of most news. Answers have a budget of their
     * own, so that a busy room cannot push them out. Only a page that goes on asking in its sleep
     * reaches that one, and its commands time out.
     */
    private fun trim() {
        trim { it.isFromRoom }
        trim { it == Kind.Answer }
    }

    private fun trim(isLimited: (Kind) -> Boolean) {
        var held = entries.sumOf { if (isLimited(it.kind)) it.bytes else 0 }
        if (held <= MaxHeldBytes) return
        removeAll { entry ->
            val isGone = held > MaxHeldBytes && isLimited(entry.kind)
            if (isGone) held -= entry.bytes
            isGone
        }
    }

    companion object {
        /** For what the room says, and again for answers. */
        const val MaxHeldBytes = 256 * 1024

        /** A page this far behind gets the newest state instead of every step. */
        const val MaxWaiting = 400
        const val MaxWaitingBytes = 2 * 1024 * 1024
    }
}
