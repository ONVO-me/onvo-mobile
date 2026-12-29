package me.onvo.play.session

/**
 * The only way between a session and the web view with its page: the app's end of the message
 * channel. One port belongs to one document. A document that is replaced or reloaded gets a new
 * one, so nothing of one page can reach the next.
 */
interface PagePort {
    /**
     * Hands messages to the page, each one the text of a JSON object, in this order.
     *
     * Returns when the page has taken them, not when they are posted. The session waits for that
     * before it sends more, so that a page which cannot follow gets the newest state later
     * instead of a growing queue. Called on a background thread that must not be blocked: go to
     * the main thread with `withContext`. A failure ends the connection.
     */
    suspend fun send(messages: List<String>)

    /**
     * Set by the session before it sends the first message, and null again after the end. Call it
     * from any one thread with the text of every message in the order the page sent them.
     * `gesture` says that the player touched the game right before.
     */
    var onMessage: ((message: String, gesture: Boolean) -> Unit)?
}

/**
 * Encodes a batch of already-serialized JSON message objects into a single JSON array string with
 * an exact pre-allocated [StringBuilder] capacity to minimize allocations during high-frequency
 * multiplayer room ticks. Safe to call off the main thread.
 */
fun encodeGameMessageBatch(messages: List<String>): String {
    if (messages.isEmpty()) return "[]"
    var capacity = 2 + (messages.size - 1)
    for (i in messages.indices) capacity += messages[i].length
    return buildString(capacity) {
        append('[')
        for (i in messages.indices) {
            if (i > 0) append(',')
            append(messages[i])
        }
        append(']')
    }
}
