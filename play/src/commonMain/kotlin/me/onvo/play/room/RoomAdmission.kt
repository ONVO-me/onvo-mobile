package me.onvo.play.room

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.RoomWait
import me.onvo.play.json.RawJSON
import me.onvo.play.network.PlayAPI
import me.onvo.play.network.PlayEndpoint
import me.onvo.play.network.PlayEnvironment
import me.onvo.play.network.decoded

/** Gets a ticket, waiting in line when the service says so, and takes the seat with it. */
internal class RoomAdmission(
    private val api: PlayAPI,
    private val grant: String,
    private val environment: PlayEnvironment,
    private val progress: (RoomWait) -> Unit,
) {
    sealed interface Door {
        data object Create : Door

        data class Join(
            val room: String,
        ) : Door
    }

    private val time get() = environment.time

    suspend fun enter(
        door: Door,
        options: RawJSON,
    ): RoomConnection {
        val ticket = acquire(door, options)
        if (!RoomRules.isRoomID(ticket.roomId)) throw PlayError.serviceUnavailable
        val url = PlayEndpoint.socket(ticket.socketUrl, api.endpoint.socket)
        val handshake = SeatHandshake(ticket.roomId, ticket.shard, environment) { progress(RoomWait.Approval(it)) }
        val seat = connect(handshake, ticket, url)
        return RoomConnection.open(seat, ticket, url, SeatService(api, grant, ticket.roomId), environment)
    }

    // Ticket

    /**
     * Only an explicit answer to wait is ever repeated. After a timeout the outcome is unknown,
     * and a second request could create a second room.
     */
    private suspend fun acquire(
        door: Door,
        options: RawJSON,
    ): SeatTicket {
        val path =
            when (door) {
                Door.Create -> "rooms"
                is Door.Join -> "rooms/${door.room}/join"
            }
        var isInLine = false
        try {
            while (true) {
                val refusal =
                    try {
                        return api.play(path, body = options, grant = grant).decoded()
                    } catch (error: PlayError) {
                        error
                    }
                val delay = refusal.retryAfter ?: throw refusal
                if (door is Door.Join && refusal.code == "connection_capacity" && refusal.status == 429) {
                    progress(RoomWait.Capacity)
                } else if (door is Door.Create && refusal.code == "room_queued") {
                    isInLine = true
                    progress(RoomWait.Queue(refusal.queuePosition ?: 0))
                } else {
                    throw refusal
                }
                time.sleep(delay.coerceIn(1.seconds, 15.seconds) + (time.random() * 250).toInt().milliseconds)
            }
        } catch (cancellation: CancellationException) {
            if (isInLine) leaveLine()
            throw cancellation
        }
    }

    /** The caller is gone already, so this one request runs on its own and ends by itself. */
    private fun leaveLine() {
        CoroutineScope(environment.dispatcher).launch {
            try {
                api.play("queue/cancel", body = RawJSON.objectOf(), grant = grant)
            } catch (_: PlayError) {
                // The place in line also ends without this, only later.
            }
        }
    }

    // Socket

    /**
     * A connection that never opened cannot have carried the one-use ticket, so it may be tried
     * again within the original five seconds. Later failures never reuse a ticket.
     */
    private suspend fun connect(
        handshake: SeatHandshake,
        ticket: SeatTicket,
        url: String,
    ): SeatHandshake.Seat {
        val deadline = time.now() + HANDSHAKE_LIMIT
        for (attempt in 0 until UPGRADE_ATTEMPTS) {
            try {
                return handshake.take(ticket, url, deadline - time.now())
            } catch (_: SeatHandshake.NeverOpened) {
                if (attempt == UPGRADE_ATTEMPTS - 1) break
                val delay = ((150 shl attempt) + time.random() * 150).toInt().milliseconds
                if (time.now() + delay >= deadline) throw PlayError.timeout
                time.sleep(delay)
            }
        }
        throw PlayError.connectionLost
    }

    private companion object {
        val HANDSHAKE_LIMIT = 5.seconds
        const val UPGRADE_ATTEMPTS = 3
    }
}
