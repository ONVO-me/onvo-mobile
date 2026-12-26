package me.onvo.data.live

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import me.onvo.data.api.ApiJson
import me.onvo.domain.live.AccountCounts
import me.onvo.domain.live.AccountTopics

internal sealed interface AccountEvent {
    /** The connection stands. Nothing from before it is repeated. */
    data class Ready(
        val idle: Duration,
    ) : AccountEvent

    data class Changed(
        val topics: AccountTopics,
    ) : AccountEvent

    data class Counts(
        val counts: AccountCounts,
    ) : AccountEvent

    data object Alive : AccountEvent
}

/**
 * Gives the frames of `GET /events/stream` their meaning.
 *
 * Events are numbered from 0 on every connection, and a sign of life repeats the last number. A
 * gap means that something was lost, so the connection has to start again.
 */
internal class AccountEventReader {
    class Unexpected : IllegalStateException("Not an event of the account")

    class Gap : IllegalStateException("An event of the account is missing")

    private var isReady = false

    /** Null before the first event, and with older servers that send no numbers. */
    private var last: Int? = null

    fun read(message: EventStreamParser.Output): AccountEvent? = when (message) {
        is EventStreamParser.Output.Retry -> null
        is EventStreamParser.Output.Comment -> {
            if (!isReady) throw Unexpected()
            if (last != null && message.text.toIntOrNull() != last) throw Gap()
            AccountEvent.Alive
        }
        is EventStreamParser.Output.Event -> if (isReady) next(message.event) else start(message.event)
    }

    private fun start(event: ServerEvent): AccountEvent {
        val idle = event.data.toIntOrNull()
        if (event.name != "ready" || idle == null || idle !in 1..600 || (event.id != null && event.id != "0")) throw Unexpected()
        isReady = true
        last = if (event.id == null) null else 0
        return AccountEvent.Ready(idle.seconds)
    }

    private fun next(event: ServerEvent): AccountEvent {
        last?.let {
            if (event.id != (it + 1).toString()) throw Gap()
            last = it + 1
        }
        return when (event.name) {
            "change" -> {
                val mask = event.data.toIntOrNull()?.takeIf { it > 0 } ?: throw Unexpected()
                val topics = AccountTopics(mask) and AccountTopics.All
                // Only topics that this version of the app does not have.
                if (topics.isEmpty) AccountEvent.Alive else AccountEvent.Changed(topics)
            }
            "counts" -> AccountEvent.Counts(counts(event.data))
            else -> AccountEvent.Alive
        }
    }

    private fun counts(data: String): AccountCounts {
        val numbers = (ApiJson.parseToJsonElement(data) as? JsonArray)?.map { (it as? JsonPrimitive)?.intOrNull ?: -1 }
        if (numbers == null || numbers.size < 6 || numbers.any { it < 0 }) throw Unexpected()
        return AccountCounts(numbers[0], numbers[1], numbers[2], numbers[3], numbers[4], numbers[5])
    }
}
