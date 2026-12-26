package me.onvo.data.posts

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.data.api.jsonBody
import me.onvo.data.session.untilAccountChanges
import me.onvo.domain.session.SessionGeneration

/**
 * Tells the server what this person really looked at. One impression keeps a post away from Home
 * for days, so only cards that were truly visible are reported, once per login.
 */
internal class FeedEventReporter(
    private val scope: CoroutineScope,
    private val wait: Duration = 1500.milliseconds,
    private val send: suspend (List<JsonObject>) -> EmptyResult<AppError>,
) {
    private data class Event(
        val id: Long,
        val type: String,
        val dwell: Long? = null,
        val login: Long = SessionGeneration.current,
    ) {
        val body: JsonObject get() = jsonBody("id" to id, "type" to type, "dwell_ms" to dwell)
    }

    /** Null sends what is waiting. */
    private val inbox = Channel<Event?>(Channel.UNLIMITED)

    // Only the one coroutine below touches these.
    private val queue = mutableListOf<Event>()
    private val seen = LinkedHashSet<Long>()
    private var login = SessionGeneration.current
    private var timer: Job? = null

    init {
        scope.launch { for (event in inbox) take(event) }
    }

    fun impression(messageId: String) = add(messageId, "impression")

    /** Less than a second is not reading. */
    fun dwell(
        messageId: String,
        milliseconds: Long,
    ) {
        if (milliseconds >= MIN_DWELL) add(messageId, "dwell", milliseconds.coerceAtMost(MAX_DWELL))
    }

    fun open(messageId: String) = add(messageId, "open")

    fun flush() {
        inbox.trySend(null)
    }

    private fun add(
        messageId: String,
        type: String,
        dwell: Long? = null,
    ) {
        messageId.toLongOrNull()?.let { inbox.trySend(Event(it, type, dwell)) }
    }

    private suspend fun take(event: Event?) {
        if (login != SessionGeneration.current) {
            // What is left would count for the next person.
            login = SessionGeneration.current
            queue.clear()
            seen.clear()
        }
        if (event == null) return deliver()
        if (event.login != login) return
        if (event.type == "impression") {
            if (!seen.add(event.id)) return
            if (seen.size > REMEMBERED) seen.remove(seen.first())
        }
        queue += event
        if (queue.size >= BATCH) {
            deliver()
        } else if (timer?.isActive != true) {
            timer =
                scope.launch {
                    delay(wait)
                    flush()
                }
        }
    }

    private suspend fun deliver() {
        timer?.cancel()
        timer = null
        if (queue.isEmpty()) return
        val batch = queue.toList()
        queue.clear()
        if (untilAccountChanges { send(batch.map { it.body }) } !is AppResult.Success) {
            // The server may have stored the batch, so it is never sent again. Its cards may be
            // observed once more.
            batch.filter { it.type == "impression" }.forEach { seen.remove(it.id) }
        }
    }

    private companion object {
        const val BATCH = 25
        const val REMEMBERED = 2048
        const val MIN_DWELL = 1000L
        const val MAX_DWELL = 600_000L
    }
}
