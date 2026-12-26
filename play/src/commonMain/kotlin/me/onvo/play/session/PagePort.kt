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
