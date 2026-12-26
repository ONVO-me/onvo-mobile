package me.onvo.play.room

import kotlinx.serialization.Serializable
import me.onvo.play.contract.DocumentStore
import me.onvo.play.contract.PlayError
import me.onvo.play.json.RawJSON
import me.onvo.play.network.PlayAPI
import me.onvo.play.network.RemoteDocuments
import me.onvo.play.network.decoded

/** The right to one seat, usable once on the socket. */
@Serializable
internal class SeatTicket(
    val ticket: String,
    val roomId: String,
    /** The room worker, part of the subprotocol. */
    val shard: String? = null,
    /** 1 when this room speaks the binary movement form. */
    val motion: Int? = null,
    val renewAfterMs: Double? = null,
    /** How long the service keeps the seat of a lost connection. */
    val recoveryMs: Double? = null,
    val socketUrl: String? = null,
) {
    val usesMotion: Boolean get() = motion == 1
}

/**
 * The calls of a room that keep a seat alive. They stay on the grant it was entered with, because
 * the seat belongs to that grant.
 */
internal class SeatService(
    private val api: PlayAPI,
    private val grant: String,
    private val room: String,
) {
    @Serializable
    private class Renewal(
        val renewAfterMs: Double? = null,
    )

    suspend fun resume(): SeatTicket = call("/resume").decoded()

    /** Returns when to renew the next time, in milliseconds. */
    suspend fun renew(): Double? = call("/renew").decoded<Renewal>().renewAfterMs

    /** @param isCurrent false once a group collection belongs to an older group. */
    fun documents(
        collection: String,
        scope: String? = null,
        isCurrent: suspend () -> Boolean = { true },
    ): DocumentStore {
        val path = "rooms/$room/storage/$collection"
        val query = scope?.let { "?scope=$it" }.orEmpty()
        return RemoteDocuments { suffix, method, body ->
            if (!isCurrent()) throw PlayError("group_changed")
            val answer = api.play(path + suffix + query, method, body, grant)
            if (!isCurrent()) throw PlayError("group_changed")
            answer
        }
    }

    private suspend fun call(action: String): RawJSON = api.play("rooms/$room$action", body = RawJSON.objectOf(), grant = grant)
}
