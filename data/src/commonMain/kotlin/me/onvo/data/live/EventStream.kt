package me.onvo.data.live

import io.ktor.client.HttpClient
import io.ktor.client.plugins.retry
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.prepareRequest
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.utils.io.readAvailable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import me.onvo.data.api.ApiRequest
import me.onvo.data.api.describe

/** The head of the long answer of an event route. */
internal data class EventStreamHead(
    val status: Int,
    val contentType: String?,
    val retryAfter: Duration? = null,
)

/** Opens the long answer of an event route. Tests replace it with a script. */
internal fun interface EventStreamTransport {
    /**
     * Calls [head] once, and goes on only when that returns true. Then hands every portion of the
     * body to [portion] and returns when the server has ended it.
     */
    suspend fun open(
        request: ApiRequest,
        head: (EventStreamHead) -> Boolean,
        portion: suspend (ByteArray) -> Unit,
    )
}

/** Signs, renews and logs like every other request. Only its limits of time are different. */
internal class HttpEventStreamTransport(
    private val http: HttpClient,
) : EventStreamTransport {
    override suspend fun open(
        request: ApiRequest,
        head: (EventStreamHead) -> Boolean,
        portion: suspend (ByteArray) -> Unit,
    ) {
        val call =
            http.prepareRequest {
                describe(request)
                header(HttpHeaders.Accept, "text/event-stream")
                retry { noRetry() }
                timeout {
                    requestTimeoutMillis = Long.MAX_VALUE
                    // `EventStream` notices silence itself, and much earlier than this.
                    socketTimeoutMillis = 180_000
                    connectTimeoutMillis = 10_000
                }
            }
        call.execute { response ->
            // ONVO sends seconds, never a date.
            val retryAfter =
                response.headers[HttpHeaders.RetryAfter]
                    ?.toLongOrNull()
                    ?.coerceIn(0, 3600)
                    ?.seconds
            if (!head(EventStreamHead(response.status.value, response.headers[HttpHeaders.ContentType], retryAfter))) return@execute
            val body = response.bodyAsChannel()
            val buffer = ByteArray(4096)
            while (true) {
                val count = body.readAvailable(buffer)
                if (count < 0) break
                if (count > 0) portion(buffer.copyOf(count))
            }
        }
    }
}

/**
 * Reads a route that sends events, one connection at a time.
 *
 * Reconnecting is up to the caller, because only the caller knows what a gap means.
 */
internal class EventStream(
    private val transport: EventStreamTransport,
    /** The largest event, in bytes. */
    private val limit: Int = 64 * 1024,
) {
    /** Why a connection is over. */
    sealed interface Ending {
        /** The server closed it in good order. */
        data object Closed : Ending

        /** There is nothing to watch. */
        data object NoContent : Ending

        /** Nothing arrived for too long. */
        data object Silent : Ending

        data class Refused(
            val status: Int,
            val retryAfter: Duration?,
        ) : Ending

        data object NotAStream : Ending

        /** The network, or something that is not what was agreed. */
        data class Broken(
            val cause: Throwable,
        ) : Ending
    }

    /**
     * Hands every message to [receive] until the connection is over.
     *
     * [silence] is how long the connection may be quiet, from the first attempt on. [receive] can
     * return another limit for the time from there. Whatever it throws ends the connection.
     */
    suspend fun read(
        request: ApiRequest,
        silence: Duration,
        receive: (EventStreamParser.Output) -> Duration?,
    ): Ending = coroutineScope {
        val signals = Channel<Signal>(Channel.BUFFERED)
        val reader =
            launch {
                val ending =
                    try {
                        connect(request, signals)
                    } catch (problem: Throwable) {
                        // An account that changed also arrives as a cancellation, but not of this job.
                        currentCoroutineContext().ensureActive()
                        Ending.Broken(problem)
                    }
                signals.send(Signal.End(ending))
            }
        val parser = EventStreamParser(limit)
        var quiet = silence
        var ending: Ending? = null
        while (ending == null) {
            when (val signal = withTimeoutOrNull(quiet) { signals.receive() }) {
                null -> ending = Ending.Silent
                is Signal.End -> ending = signal.ending
                is Signal.Portion ->
                    try {
                        parser.feed(signal.bytes).forEach { message -> receive(message)?.let { quiet = it } }
                    } catch (problem: Exception) {
                        currentCoroutineContext().ensureActive()
                        ending = Ending.Broken(problem)
                    }
            }
        }
        reader.cancel()
        ending
    }

    private suspend fun connect(
        request: ApiRequest,
        signals: Channel<Signal>,
    ): Ending {
        var refusal: Ending? = null
        transport.open(
            request,
            head = { head ->
                refusal =
                    when {
                        head.status == 204 -> Ending.NoContent
                        head.status != 200 -> Ending.Refused(head.status, head.retryAfter)
                        head.contentType?.lowercase()?.startsWith("text/event-stream") != true -> Ending.NotAStream
                        else -> null
                    }
                refusal == null
            },
            portion = { signals.send(Signal.Portion(it)) },
        )
        return refusal ?: Ending.Closed
    }

    private sealed interface Signal {
        class Portion(
            val bytes: ByteArray,
        ) : Signal

        class End(
            val ending: Ending,
        ) : Signal
    }
}
