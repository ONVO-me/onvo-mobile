package me.onvo.play.network

import java.security.SecureRandom
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.channels.trySendBlocking
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString
import okio.IOException
import okio.buffer

/**
 * `PlaySocket` on a connection that OkHttp opens and upgrades.
 *
 * OkHttp's own WebSocket has no ping on demand, takes messages of any size into memory and reads
 * on when nobody keeps up. So the frames are handled here. One thread reads and one writes for as
 * long as the connection lives. The reader decides about the end and reports it.
 */
internal class OkHttpSocket(
    private val client: OkHttpClient,
    private val url: String,
    private val subprotocol: String?,
    quietLimit: Duration,
    answerLimit: Duration,
) : PlaySocket {
    private class Ping(
        val number: Long,
        val answer: (Boolean) -> Unit,
    )

    // When nobody reads, this fills up, then the reader waits, and in the end the server does.
    private val output = Channel<SocketEvent>(64)
    override val events: ReceiveChannel<SocketEvent> = output

    private val inFlight = AtomicInteger()
    override val bufferedBytes: Int get() = inFlight.get()

    private val outbox = LinkedBlockingQueue<WebSocketFrame>()
    private val waitingPongs = AtomicInteger()

    // Guarded by `lock`, which is never held while something waits or answers.
    private val lock = Any()
    private var call: Call? = null
    private var connection: okio.Socket? = null
    private var isClosing = false
    private var isOver = false
    private var pingCount = 0L
    private var pings = emptyList<Ping>()

    private val quietNanos = quietLimit.inWholeNanoseconds
    private val answerNanos = answerLimit.inWholeNanoseconds

    /** Opens once the reader has stopped. */
    private val readerEnd = CountDownLatch(1)

    @Volatile
    private var lastHeard = System.nanoTime()

    /** False while a message waits for its turn. The silence is our own then. */
    @Volatile
    private var isListening = true

    fun start() = startThread("onvo-room-read", ::read)

    private fun startThread(
        name: String,
        body: () -> Unit,
    ) {
        val thread = Thread(body, name)
        thread.isDaemon = true
        thread.priority = Thread.NORM_PRIORITY + 1
        thread.start()
    }

    // The owner's side

    override fun send(text: String) = send(WebSocketFrame(WebSocketFrame.TEXT, text.encodeToByteArray()))

    override fun send(bytes: ByteArray) = send(WebSocketFrame(WebSocketFrame.BINARY, bytes))

    private fun send(frame: WebSocketFrame) {
        synchronized(lock) {
            if (isClosing || isOver) return
            inFlight.addAndGet(frame.payload.size)
            outbox.add(frame)
        }
    }

    override fun ping(answer: (Boolean) -> Unit) {
        val isAccepted =
            synchronized(lock) {
                val isAlive = !isClosing && !isOver
                if (isAlive) {
                    pingCount += 1
                    pings = pings + Ping(pingCount, answer)
                    outbox.add(WebSocketFrame(WebSocketFrame.PING, pingCount.toString().encodeToByteArray()))
                }
                isAlive
            }
        if (!isAccepted) answer(false)
    }

    override fun close(
        code: Int,
        reason: String,
    ) {
        val unfinishedCall =
            synchronized(lock) {
                if (isClosing) return
                isClosing = true
                outbox.add(WebSocketFrame.close(code, reason))
                call.takeIf { connection == null }
            }
        unfinishedCall?.cancel()
        output.cancel()
        failPings()
    }

    // The reader

    private fun read() {
        var end = SocketEvent.Closed(LOST, "")
        var farewell: WebSocketFrame? = null
        try {
            open()?.let { connection ->
                end = listen(connection)
                // The answer to a close frame repeats its code.
                farewell = if (end.code == NO_CODE) WebSocketFrame(WebSocketFrame.CLOSE, ByteArray(0)) else WebSocketFrame.close(end.code)
            }
        } catch (violation: WebSocketViolation) {
            end = SocketEvent.Closed(violation.code, violation.reason)
            farewell = WebSocketFrame.close(violation.code, violation.reason)
        } catch (_: IOException) {
            // Lost, like everything that ends without a close frame.
        } catch (_: IllegalArgumentException) {
            // Not an address that can be opened.
        }
        finish(end, farewell)
    }

    private fun open(): okio.Socket? {
        val key = ByteArray(16).also { SecureRandom().nextBytes(it) }.toByteString().base64()
        val request =
            Request
                .Builder()
                .url(url)
                .header("Upgrade", "websocket")
                .header("Connection", "Upgrade")
                .header("Sec-WebSocket-Key", key)
                .header("Sec-WebSocket-Version", "13")
                .apply { if (subprotocol != null) header("Sec-WebSocket-Protocol", subprotocol) }
                .build()
        val call = client.newCall(request)
        synchronized(lock) {
            if (isClosing) return null
            this.call = call
        }
        val response = call.execute()
        val opened = if (isUpgrade(response, key)) response.socket else null
        if (opened == null) {
            response.close()
            return null
        }
        // The deadline of the upgrade would end a quiet room.
        opened.source.timeout().clearTimeout()
        opened.sink.timeout().timeout(WRITE_SECONDS, TimeUnit.SECONDS)
        synchronized(lock) {
            if (isClosing) {
                opened.cancel()
                return null
            }
            connection = opened
        }
        output.trySend(SocketEvent.Opened)
        lastHeard = System.nanoTime()
        startThread("onvo-room-write") { write(opened) }
        return opened
    }

    private fun isUpgrade(
        response: Response,
        key: String,
    ): Boolean {
        val accept = "${key}258EAFA5-E914-47DA-95CA-C5AB0DC85B11".encodeUtf8().sha1().base64()
        val protocol = response.header("Sec-WebSocket-Protocol")
        return response.code == 101 &&
            response.header("Upgrade").equals("websocket", ignoreCase = true) &&
            response.header("Sec-WebSocket-Accept") == accept &&
            (protocol == null || protocol == subprotocol) &&
            // None were offered.
            response.header("Sec-WebSocket-Extensions").isNullOrBlank()
    }

    /** Delivers messages until the other side closes. */
    private fun listen(connection: okio.Socket): SocketEvent.Closed {
        val reader = WebSocketReader(connection.source.buffer(), MAX_MESSAGE_BYTES) { lastHeard = System.nanoTime() }
        while (true) {
            val frame = reader.next()
            when (frame.opcode) {
                WebSocketFrame.TEXT ->
                    try {
                        if (!deliver(SocketEvent.Text(frame.payload.decodeToString(throwOnInvalidSequence = true)))) {
                            return SocketEvent.Closed(1000, "")
                        }
                    } catch (_: CharacterCodingException) {
                        throw WebSocketViolation(1007, "bad_text")
                    }
                WebSocketFrame.BINARY -> if (!deliver(SocketEvent.Binary(frame.payload))) return SocketEvent.Closed(1000, "")
                WebSocketFrame.PING -> answer(frame)
                WebSocketFrame.PONG -> heardPong(frame.payload.decodeToString().toLongOrNull() ?: 0)
                WebSocketFrame.CLOSE -> return closed(frame.payload)
            }
        }
    }

    private fun closed(payload: ByteArray): SocketEvent.Closed {
        if (payload.size < 2) return SocketEvent.Closed(NO_CODE, "")
        val code = (payload[0].toInt() and 0xFF shl 8) or (payload[1].toInt() and 0xFF)
        return SocketEvent.Closed(code, payload.decodeToString(2, payload.size))
    }

    /** Waits for room in the channel. A local close ends the wait. */
    private fun deliver(event: SocketEvent): Boolean {
        isListening = false
        val sent = output.trySendBlocking(event)
        lastHeard = System.nanoTime()
        isListening = true
        return !sent.isClosed
    }

    private fun answer(ping: WebSocketFrame) {
        // Nobody needs more answers than this from a client that can not get rid of them.
        if (waitingPongs.get() >= MAX_WAITING_PONGS) return
        waitingPongs.incrementAndGet()
        outbox.add(WebSocketFrame(WebSocketFrame.PONG, ping.payload))
    }

    private fun heardPong(number: Long) {
        val answered =
            synchronized(lock) {
                val (answered, waiting) = pings.partition { it.number <= number }
                pings = waiting
                answered
            }
        answered.forEach { it.answer(true) }
    }

    private fun failPings() {
        val failed = synchronized(lock) { pings.also { pings = emptyList() } }
        failed.forEach { it.answer(false) }
    }

    private fun finish(
        end: SocketEvent.Closed,
        farewell: WebSocketFrame?,
    ) {
        val connection =
            synchronized(lock) {
                isOver = true
                if (farewell != null) outbox.add(farewell)
                outbox.add(stop)
                connection
            }
        readerEnd.countDown()
        // Without a farewell the connection is broken. This also frees a writer that is stuck.
        if (farewell == null) connection?.cancel()
        failPings()
        // The last event gets through also when the owner is far behind.
        output.trySendBlocking(end)
        output.close()
    }

    // The writer

    private fun write(connection: okio.Socket) {
        val writer = WebSocketWriter(connection.sink.buffer())
        val tick = minOf(quietNanos, answerNanos) / 4
        var askedAt: Long? = null
        try {
            while (true) {
                val frame = outbox.poll(tick, TimeUnit.NANOSECONDS)
                if (frame === stop) return
                if (frame != null) {
                    writer.write(frame)
                    // What waits already goes out together.
                    if (outbox.isEmpty() || frame.opcode == WebSocketFrame.CLOSE) writer.flush()
                    when (frame.opcode) {
                        WebSocketFrame.TEXT, WebSocketFrame.BINARY -> inFlight.addAndGet(-frame.payload.size)
                        WebSocketFrame.PONG -> waitingPongs.decrementAndGet()
                        WebSocketFrame.CLOSE -> {
                            // The other side answers and ends the connection. On a dead path nobody does.
                            readerEnd.await(CLOSE_SECONDS, TimeUnit.SECONDS)
                            return
                        }
                    }
                }
                val now = System.nanoTime()
                when {
                    !isListening || now - lastHeard < quietNanos -> askedAt = null
                    askedAt == null -> {
                        askedAt = now
                        writer.write(WebSocketFrame(WebSocketFrame.PING, ByteArray(0)))
                        writer.flush()
                    }
                    now - askedAt > answerNanos -> return
                }
            }
        } catch (_: IOException) {
            // The reader notices the same loss and reports it.
        } finally {
            connection.cancel()
        }
    }

    private companion object {
        /** A room with every seat taken and a full game state stays far below this. */
        const val MAX_MESSAGE_BYTES = 1L shl 20
        const val MAX_WAITING_PONGS = 8

        /** Seconds that one write may take. */
        const val WRITE_SECONDS = 15L
        const val CLOSE_SECONDS = 5L

        /** The code for a loss without a close frame. */
        const val LOST = 1006

        /** The code for a close frame without one. */
        const val NO_CODE = 1005

        /** Tells the writer that the reader is done. */
        val stop = WebSocketFrame(-1, ByteArray(0))
    }
}
