package me.onvo.play.session

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import me.onvo.play.contract.GamePanelRequest
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.RoomCollection
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.SessionEvent
import me.onvo.play.json.JSONSlices
import me.onvo.play.json.JSONValue
import me.onvo.play.json.RawJSON
import me.onvo.play.room.RoomRules
import me.onvo.play.session.GameSession.Page

// What the page is told, and what it may ask for.

internal const val MaxPayloadBytes = 8192
internal const val MaxLinkBytes = 32 * 1024

// To the page

internal fun GameSession.send(message: PageMessage) {
    if (pageState != Page.None) outbox.add(message.kind, message.json.text)
}

internal fun GameSession.sendView() {
    if (!isSoloLoaded) return
    val view =
        room?.let { GameView.json(it, sessionID) }
            ?: GameView.json(
                GameView.Solo(
                    session = sessionID,
                    seat = soloSeat,
                    isEntering = entry != null,
                    isSignedIn = playsOpenly,
                    name = nickname,
                    leaveReason = leaveReason,
                    save = soloSave,
                    version = soloVersion,
                ),
            )
    send(PageMessage.view(view, documents.mode, personalLink?.role))
}

/** Settings only reach a game that is running, and only when they changed. */
internal fun GameSession.tell(message: PageMessage) {
    if (pageState != Page.Running || told[message.kind] == message.json) return
    told[message.kind] = message.json
    send(message)
}

internal fun GameSession.tellGraphics() {
    val offered = graphicsNames.mapNotNull { name -> graphics[name]?.let { name to it } }
    if (offered.isNotEmpty()) tell(PageMessage.graphics(offered))
}

/** A page that has just started knows none of the settings. */
private fun GameSession.tellEverything() {
    tellGraphics()
    isSoundOn?.let { tell(PageMessage.sound(it)) }
    look?.let { (x, y) -> if (hasLook) tell(PageMessage.look(x, y)) }
    viewport?.let { tell(PageMessage.viewport(it)) }
    isFocused?.let { tell(PageMessage.focus(it)) }
}

// From the page

internal fun GameSession.handle(message: PageInbox.Message) {
    if (message.page != pageNumber || (pageState != Page.Starting && pageState != Page.Running)) return
    val command = JSONSlices.orNull(message.text) ?: return
    val type = command.string("type")
    if (pageState == Page.Starting) {
        when (type) {
            "ready" -> started(command)
            "failure" -> {
                pageState = Page.Failed
                report(SessionEvent.Failed)
            }
        }
        return
    }
    when (type) {
        "room", "chat", "profile" -> if (message.gesture) openPanel(type, command)
        "positions" -> spread(command)
        "signal", "sync" -> move(type, command)
        else -> run(type, command, message.gesture)
    }
}

private fun GameSession.started(command: JSONSlices) {
    pageState = Page.Running
    hasLook = command.value("hasLook")?.bool == true
    val names = command.value("graphics")?.array.orEmpty()
    graphicsNames = names.take(8).mapNotNull { it.string }.filter { it.length < 24 }
    report(SessionEvent.Ready(hasLook, graphicsNames))
    tellEverything()
}

/** The game may only point at the shared interface, and only for a player who just touched it. */
private fun GameSession.openPanel(
    type: String,
    command: JSONSlices,
) {
    if (!game.online || service == null || isFocused == false || command.string("session") != sessionID) return
    val panel =
        when (type) {
            "room" -> GamePanelRequest.Room
            "chat" -> GamePanelRequest.Chat
            else -> {
                val seat = command.string("seat") ?: return
                if (room?.member(seat) == null) return
                GamePanelRequest.Profile(seat)
            }
        }
    report(SessionEvent.Panel(panel))
}

private fun GameSession.spread(command: JSONSlices) {
    if (command.string("session") != sessionID || !limits.takePositions(now())) return
    val room = room ?: return
    val positions = command.value("positions") as? JSONValue.Object ?: return
    // One pass over what the page sent, however long it is.
    val seats = room.members.mapTo(mutableSetOf()) { it.id }
    val points = mutableMapOf<String, List<Double>>()
    for ((key, value) in positions.members) {
        val values = value.array ?: continue
        if (values.size !in 2..3) continue
        val point = values.mapNotNull { it.double }
        val seat = key.value
        if (point.size == values.size && seat in seats) points[seat] = point
    }
    if (points.isNotEmpty()) report(SessionEvent.Positions(points))
}

/** Signals have no answer. One that is refused is lost, like one the network drops. */
private fun GameSession.move(
    type: String,
    command: JSONSlices,
) {
    if (!limits.takeMotion(now())) return
    val link = link ?: return
    val room = room ?: return
    if (command.string("session") != sessionID) return
    val data = command["payload"] ?: return
    val toGroup =
        when (Target.orNull(command)) {
            Target.Everyone -> false
            Target.Group -> if (isCurrentGroup(command, room)) true else return
            else -> return
        }
    if (type == "signal") {
        start { ignoringRefusals { link.signal("play", data, toGroup) } }
    } else {
        val name = SyncPrefix + (command.string("name") ?: return)
        if (!RoomRules.isEventName(name)) return
        // The page's own part has the same rules as the whole name.
        if (!RoomRules.isEventName(name.removePrefix(SyncPrefix))) return
        start { ignoringRefusals { link.sync(name, data, toGroup) } }
    }
}

private suspend fun ignoringRefusals(work: suspend () -> Unit) {
    try {
        work()
    } catch (_: Exception) {
        // The next position is on its way already. Nothing cancels this from outside.
    }
}

private fun isCurrentGroup(
    fields: JSONSlices,
    room: RoomSnapshot,
): Boolean = room.audience.scope?.let { it == fields.string("groupScope") } == true

/**
 * Everything reaches the room in the order the game sent it, without waiting for answers. That
 * holds because the work runs in place up to where the room takes over. A step on any other
 * thread would mix them up, and an old position could then replace a newer one.
 */
private fun GameSession.start(work: suspend () -> Unit) {
    scope.launch(start = CoroutineStart.UNDISPATCHED) { work() }
}

// Commands with an answer

private fun GameSession.run(
    type: String?,
    command: JSONSlices,
    gesture: Boolean,
) {
    val id = command.value("id")?.long ?: return
    if (!limits.takeCommand(now())) return send(PageMessage.refusal(id, "rate_limit"))
    try {
        if (command.string("session") != sessionID) throw PlayError("session_changed")
        // On the way into a room a late command for it must not end up in the solo save.
        if (link == null && entry != null && (type == "save" || type == "event")) throw PlayError("joining")
        when (type) {
            "storage" -> store(command["payload"], id)
            "event" -> emit(checkedPayload(command), id)
            "save" -> save(checkedPayload(command), command.value("version")?.int, id)
            "instance" -> ask(command["payload"], gesture, id)
            else -> throw PlayError("invalid_command")
        }
    } catch (error: PlayError) {
        send(PageMessage.refusal(id, PageErrors.command(error)))
    }
}

/** The page asks something of its personal link. The app answers, also after a question to the player. */
private fun GameSession.ask(
    payload: RawJSON?,
    gesture: Boolean,
    id: Long,
) {
    val port = personalLink ?: throw PlayError("unavailable")
    if (payload == null || payload.byteCount > MaxLinkBytes) throw PlayError("validation_failed")
    val fields = JSONSlices.orNull(payload) ?: throw PlayError("validation_failed")
    val action = fields.string("action") ?: throw PlayError("validation_failed")
    val input = fields["input"]
    answer(id) { port.answer(action, input, gesture) }
}

private fun checkedPayload(command: JSONSlices): RawJSON {
    val payload = command["payload"]
    if (payload == null || payload.byteCount > MaxPayloadBytes) throw PlayError("too_large")
    return payload
}

/**
 * Answers when the work is done. A page that was replaced meanwhile gets no answer, because the
 * next one counts its commands from one again.
 */
private fun GameSession.answer(
    id: Long,
    work: suspend () -> RawJSON?,
) {
    val number = pageNumber
    start {
        val message =
            try {
                PageMessage.answer(id, work())
            } catch (error: Exception) {
                // Nothing cancels this from outside, so a cancelled call is a failed one too.
                PageMessage.refusal(id, PageErrors.command(error))
            }
        if (number == pageNumber) send(message)
    }
}

private fun GameSession.emit(
    payload: RawJSON,
    id: Long,
) {
    val link = link ?: throw PlayError("offline")
    val room = room ?: throw PlayError("offline")
    val fields = JSONSlices.orNull(payload) ?: throw PlayError("invalid_event")
    val data = fields["data"] ?: throw PlayError("invalid_event")
    val receiver =
        when (val target = Target.orNull(fields) ?: throw PlayError("invalid_event")) {
            Target.Everyone -> null
            is Target.Seat -> target.id
            // Named, because the player may be in another group before this gets there.
            Target.Group -> if (isCurrentGroup(fields, room)) "@group:" + room.audience.scope else throw PlayError("group_changed")
        }
    answer(id) {
        link.send("play", data, receiver)
        null
    }
}

private fun GameSession.save(
    payload: RawJSON,
    expected: Int?,
    id: Long,
) {
    val link = link
    val room = room
    if (link == null || room == null) {
        if (expected != soloVersion) throw PlayError("stale_version")
        saveSolo(payload)
        return send(PageMessage.answer(id, null))
    }
    if (!room.isHost) throw PlayError("host_only")
    if (expected == null) throw PlayError("stale_version")
    answer(id) {
        link.setState(payload, expected)
        showWorld(link)
        null
    }
}

// Storage

private fun GameSession.store(
    payload: RawJSON?,
    id: Long,
) {
    val request = StorageRequest(payload)
    val asked = sessionID
    if (!isCurrentGroup(request)) throw PlayError("group_changed")
    if (!limits.beginStorage(now())) throw PlayError("rate_limited")
    answer(id) {
        try {
            documents(request, asked)
        } finally {
            limits.endStorage()
        }
    }
}

/** The result may only reach the world, and the group, that asked for it. */
private suspend fun GameSession.documents(
    request: StorageRequest,
    asked: String,
): RawJSON {
    val result =
        try {
            // Documents of a room need the room. They are not a way around a lost connection.
            documents.run(request, link.takeIf { room?.status == RoomSnapshot.Status.Connected })
        } catch (error: Exception) {
            throw PageErrors.storage(error)
        }
    if (asked != sessionID) throw PlayError("session_changed")
    if (!isCurrentGroup(request)) throw PlayError("group_changed")
    return result
}

private fun GameSession.isCurrentGroup(request: StorageRequest): Boolean {
    val name = (request.scope as? StorageRequest.Scope.Room)?.collection ?: return true
    val room = room ?: return true
    val isOfGroup = room.collections.any { it.name == name && it.write == RoomCollection.Writers.Group }
    return !isOfGroup || request.groupScope == room.audience.scope
}

/** Whom a message is for. */
private sealed interface Target {
    data object Everyone : Target

    data object Group : Target

    data class Seat(
        val id: String,
    ) : Target

    companion object {
        /** Anything JavaScript counts as false is everyone. Null when nobody can be meant. */
        fun orNull(fields: JSONSlices): Target? {
            val to = fields["to"] ?: return Everyone
            return when (val value = JSONValue.parseOrNull(to)) {
                JSONValue.Null, JSONValue.Bool(false), JSONValue.Number(0.0) -> Everyone
                is JSONValue.String -> {
                    val seat = value.value.value
                    when {
                        seat.length > 64 -> null
                        seat.isEmpty() -> Everyone
                        seat == "@group" -> Group
                        else -> Seat(seat)
                    }
                }
                else -> null
            }
        }
    }
}
