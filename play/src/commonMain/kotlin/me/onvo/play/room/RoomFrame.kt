package me.onvo.play.room

import me.onvo.play.contract.ReleaseNotice
import me.onvo.play.contract.RoomChatMessage
import me.onvo.play.contract.RoomChatTarget
import me.onvo.play.contract.RoomDataChange
import me.onvo.play.contract.RoomEvent
import me.onvo.play.contract.RoomJoinRequest
import me.onvo.play.json.JSONError
import me.onvo.play.json.JSONSlices
import me.onvo.play.json.RawJSON

/** A text frame from the room. */
internal sealed interface RoomFrame {
    /** The host has to admit this player. [waitMs] is relative, so a wrong clock cannot shorten it. */
    class Waiting(
        val room: String?,
        val expiresAt: Double,
        val waitMs: Int?,
    ) : RoomFrame

    class Welcome(
        val room: RawJSON,
        val selfID: String,
    ) : RoomFrame

    class Room(
        val room: RawJSON,
    ) : RoomFrame

    class Requests(
        val requests: List<RoomJoinRequest>,
    ) : RoomFrame

    class Ack(
        val id: String,
        val error: String?,
        val access: RawJSON?,
    ) : RoomFrame

    /** Something for the game or the app, passed on as it is. */
    class Events(
        val events: List<RoomEvent>,
    ) : RoomFrame

    /** A type from a newer server. */
    data object Unknown : RoomFrame

    companion object {
        /** Null when the text is not a JSON object. */
        fun parse(text: String): RoomFrame? = JSONSlices.orNull(text)?.let { read(it) ?: Unknown }

        private fun read(frame: JSONSlices): RoomFrame? = when (frame.string("type")) {
            "waiting" ->
                Waiting(frame.string("roomId"), frame.value("expiresAt")?.double ?: 0.0, frame.value("waitMs")?.int)
            "welcome" -> Welcome(frame["room"] ?: return null, frame.string("selfId") ?: return null)
            "room" -> frame["room"]?.let(::Room)
            "requests" ->
                Requests(
                    frame
                        .value("requests")
                        ?.array
                        ?.mapNotNull(::joinRequest)
                        .orEmpty(),
                )
            "ack" -> frame.string("id")?.let { Ack(it, frame.string("error"), frame["access"]) }
            "signals" -> signals(frame)
            "signal" -> events(signal(frame))
            "event" -> events(event(frame))
            "chat" -> events(chat(frame)?.let(RoomEvent::Chat))
            "data" -> {
                val collection = frame.string("collection") ?: return null
                val key = frame.string("key") ?: return null
                events(RoomEvent.Data(RoomDataChange(collection, key, frame.string("revision"))))
            }
            "release" -> {
                val version = frame.value("version")?.int ?: return null
                events(RoomEvent.Release(ReleaseNotice(version, frame.value("reloadAt")?.double)))
            }
            else -> null
        }

        private fun events(event: RoomEvent?): RoomFrame? = event?.let { Events(listOf(it)) }

        private fun signals(frame: JSONSlices): RoomFrame? = try {
            frame["items"]?.elements()?.let { items -> Events(items.mapNotNull { JSONSlices.orNull(it)?.let(::signal) }) }
        } catch (_: JSONError) {
            null
        }

        private fun signal(frame: JSONSlices): RoomEvent? = RoomEvent.Signal(
            from = frame.string("from") ?: return null,
            name = frame.string("name") ?: return null,
            data = frame["data"] ?: RawJSON.Null,
        )

        private fun event(frame: JSONSlices): RoomEvent? = RoomEvent.Event(
            from = frame.string("from") ?: return null,
            name = frame.string("name") ?: return null,
            data = frame["data"] ?: RawJSON.Null,
            isPrivate = frame.value("private")?.bool ?: false,
        )

        private fun chat(frame: JSONSlices): RoomChatMessage? = RoomChatMessage(
            id = frame.string("id") ?: return null,
            from = frame.string("from") ?: return null,
            text = frame.string("text") ?: return null,
            target =
                when (frame.string("channel")) {
                    "group" -> RoomChatTarget.Group
                    "direct" -> RoomChatTarget.Direct(frame.string("to") ?: return null)
                    else -> RoomChatTarget.Room
                },
        )
    }
}
