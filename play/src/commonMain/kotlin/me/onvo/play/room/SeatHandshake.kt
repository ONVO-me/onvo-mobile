package me.onvo.play.room

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.json.RawJSON
import me.onvo.play.network.PlayEnvironment
import me.onvo.play.network.PlaySocket
import me.onvo.play.network.SocketEvent

/**
 * Turns a ticket into a seat: connects, sends the ticket as the first frame and waits for the
 * welcome, or for the host's decision before that.
 */
internal class SeatHandshake(
    private val room: String,
    private val shard: String?,
    private val environment: PlayEnvironment,
    /** Gets the end of the wait in UTC milliseconds. */
    private val onApproval: (Long) -> Unit = {},
) {
    /** The connection never opened, so the ticket was not sent and is still good. */
    class NeverOpened : Exception("never_opened")

    class Seat(
        val socket: PlaySocket,
        val snapshot: RoomSnapshot,
        /** Both sides agreed on the binary movement form. */
        val usesMotion: Boolean,
    )

    suspend fun take(
        ticket: SeatTicket,
        url: String,
        limit: Duration,
    ): Seat {
        currentCoroutineContext().ensureActive()
        if (limit <= Duration.ZERO) throw PlayError.timeout
        val socket = environment.dialer.dial(url, shard?.let { "onvo.v1.$it" })
        try {
            // One thread, so that the deadline can not strike between the welcome and its end.
            return withContext(environment.dispatcher.limitedParallelism(1)) { Attempt(this, socket, ticket).run(limit) }
        } catch (error: Throwable) {
            // Also when the seat was ready, but its owner had given up by then.
            socket.close()
            throw error
        }
    }

    private inner class Attempt(
        private val scope: CoroutineScope,
        private val socket: PlaySocket,
        private val ticket: SeatTicket,
    ) {
        private var timer: Job? = null
        private var expired: String? = null

        suspend fun run(limit: Duration): Seat {
            expireAfter(limit, "timeout")
            try {
                return Seat(socket, welcome(), ticket.usesMotion)
            } finally {
                timer?.cancel()
            }
        }

        private fun expireAfter(
            limit: Duration,
            code: String,
        ) {
            timer?.cancel()
            timer =
                scope.launch {
                    environment.time.sleep(limit)
                    expired = code
                    // Ends the events as well, and so the wait below.
                    socket.close()
                }
        }

        private suspend fun welcome(): RoomSnapshot {
            var isOpen = false
            var isWaiting = false
            while (true) {
                val event = socket.events.receiveCatching().getOrNull()
                expired?.let { throw PlayError(it) }
                when (event) {
                    null -> throw PlayError.connectionLost
                    SocketEvent.Opened -> {
                        isOpen = true
                        socket.send(
                            RawJSON
                                .objectOf(
                                    "v" to RawJSON.of(1),
                                    "type" to RawJSON.of("auth"),
                                    "ticket" to RawJSON.of(ticket.ticket),
                                    "motion" to if (ticket.usesMotion) RawJSON.of(1) else null,
                                ).text,
                        )
                    }
                    is SocketEvent.Closed -> {
                        if (!isOpen && event.code == 1006) throw NeverOpened()
                        throw PlayError(closeReason(event))
                    }
                    is SocketEvent.Binary -> refuse("bad_frame")
                    is SocketEvent.Text -> {
                        val frame = RoomFrame.parse(event.text) ?: refuse("bad_frame")
                        if (frame is RoomFrame.Waiting && !isWaiting && frame.room == room) {
                            isWaiting = true
                            // Older servers had a fixed window of one minute.
                            val window = frame.waitMs?.coerceIn(0, 86_400_000)?.milliseconds ?: 1.minutes
                            expireAfter(window + 5.seconds, "request_expired")
                            onApproval(frame.expiresAt.toLong())
                            continue
                        }
                        val snapshot = (frame as? RoomFrame.Welcome)?.let { roomSnapshot(it.room, it.selfID) }
                        if (snapshot == null || snapshot.id != room) refuse("unexpected_welcome")
                        return snapshot
                    }
                }
            }
        }

        private fun refuse(reason: String): Nothing {
            socket.close(4000, reason)
            throw PlayError(reason)
        }
    }

    companion object {
        /** The room closes with a code of its own and a reason. Everything else is a lost connection. */
        fun closeReason(event: SocketEvent.Closed): String = when {
            event.code < 4000 -> "connection_lost"
            event.reason.isEmpty() -> "denied"
            else -> event.reason
        }
    }
}
