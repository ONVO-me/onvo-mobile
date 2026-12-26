package me.onvo.play.session

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.PlayService
import me.onvo.play.contract.RoomEvent
import me.onvo.play.contract.RoomLink
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.RoomWait
import me.onvo.play.contract.SessionEvent

// Entering, following and leaving a room.

internal typealias EntryCall = suspend (PlayService, progress: (RoomWait) -> Unit) -> RoomLink

internal class WorldWait(
    val version: Int,
) {
    val isHere = CompletableDeferred<Unit>()
}

/** A game can only be in one room, and only one try to enter runs at a time. */
internal fun GameSession.startEntry(
    creating: Boolean,
    call: EntryCall,
): RoomEntry? {
    val service = service
    if (!game.online || service == null || link != null || entry != null || isClosed) return null
    val entry = RoomEntry(scope) { tryToEnter(it, service, creating, call) }
    this.entry = entry
    leaveReason = null
    report(SessionEvent.Entering(true))
    sendView()
    entry.start()
    return entry
}

private suspend fun GameSession.tryToEnter(
    entry: RoomEntry,
    service: PlayService,
    creating: Boolean,
    call: EntryCall,
) {
    var joined: RoomLink? = null
    try {
        val new = call(service) { wait -> if (entry.isActive) report(SessionEvent.Waiting(wait)) }
        joined = new
        if (creating && game.roomStartsFromSolo && entry.isActive) {
            loadSolo()
            soloSave?.let { new.setState(it, expecting = null) }
        }
        val first = new.snapshot()
        if (entry.isActive) begin(new, first, creating)
    } catch (error: Exception) {
        // A cancelled entry has nobody left to tell.
        if (entry.isActive && error != PlayError("cancelled")) {
            report(SessionEvent.EntryFailed(error as? PlayError ?: PlayError("unavailable")))
        }
    }
    // Nobody uses this seat. Others should not have to wait for it to time out.
    joined?.let { unused -> if (unused !== link) scope.launch { unused.leave() } }
    endEntry(entry)
}

internal fun GameSession.giveUpEntry() {
    val entry = entry ?: return
    entry.cancel()
    endEntry(entry)
}

internal fun GameSession.endEntry(entry: RoomEntry) {
    if (this.entry !== entry) return
    this.entry = null
    report(SessionEvent.Entering(false))
    if (link == null) sendView()
}

private fun GameSession.begin(
    link: RoomLink,
    first: RoomSnapshot,
    created: Boolean,
) {
    this.link = link
    room = first
    newestVersion = first.version
    playsOpenly = service?.hasAccount == true && first.me?.let { !it.guest && it.anonymous != true } == true
    nickname = first.me?.nickname
    sessionID = makeID()
    if (first.status == RoomSnapshot.Status.Closed) {
        leave(reason = first.reason ?: "closed")
        return
    }
    isCatchingUp = true
    roomEvents = scope.launch { link.events.collect { follow(it, link) } }
    report(SessionEvent.Entered(first, created))
    sendView()
}

/** Back to playing alone. Returns the room that still has to be told. */
internal fun GameSession.leave(reason: String?): RoomLink? {
    val old = link ?: return null
    val last = room
    link = null
    room = null
    roomEvents?.cancel()
    roomEvents = null
    sessionID = makeID()
    leaveReason = reason?.let(PageErrors::word)
    outbox.forgetRoom()
    report(SessionEvent.Left(reason, last))
    sendView()
    resumeAnswers { true }
    return old
}

private fun GameSession.follow(
    event: RoomEvent,
    source: RoomLink,
) {
    val room = room
    if (source !== link || room == null) return
    when (event) {
        is RoomEvent.Snapshot -> {
            change(room, event.room)
            newestVersion = maxOf(newestVersion, event.room.version)
            resumeAnswers { it <= newestVersion }
        }
        // The room sends everything back to its sender as well. The game knows its own moves.
        is RoomEvent.Event ->
            if (event.name == "play" && event.from != room.selfID) send(PageMessage.event(event.from, event.data))
        is RoomEvent.Signal ->
            if (event.from == room.selfID) {
                return
            } else if (event.name == "play") {
                send(PageMessage.signal(event.from, event.data))
            } else if (event.name.startsWith(SyncPrefix)) {
                send(PageMessage.sync(event.from, event.name.removePrefix(SyncPrefix), event.data, sessionID))
            }
        is RoomEvent.Chat -> report(SessionEvent.Chat(event.message))
        is RoomEvent.Data -> send(PageMessage.data(event.change, sessionID))
        is RoomEvent.Release -> report(SessionEvent.Release(event.notice))
    }
}

/**
 * The room answers a save right after it sent the new world, but the two take different ways
 * here. A game that saves again as soon as it may needs the version from that world.
 */
internal suspend fun GameSession.showWorld(source: RoomLink) {
    val version = source.snapshot().version
    if (source !== link || version <= newestVersion) return
    val wait = WorldWait(version)
    waitingForWorld += wait
    wait.isHere.await()
}

private inline fun GameSession.resumeAnswers(isReady: (Int) -> Boolean) {
    val ready = waitingForWorld.filter { isReady(it.version) }
    waitingForWorld.removeAll(ready)
    ready.forEach { it.isHere.complete(Unit) }
}

private fun GameSession.change(
    old: RoomSnapshot,
    new: RoomSnapshot,
) {
    // The stream still has what happened while entering. Going back to that would show the host
    // an empty world for a moment, and many games would then start a new one.
    if (isCatchingUp && new.status == RoomSnapshot.Status.Connected && new.version < old.version) return
    isCatchingUp = false
    room = new
    if (new.status == RoomSnapshot.Status.Closed) {
        leave(reason = new.reason ?: "closed")
        return
    }
    report(SessionEvent.Room(new))
    if (GameView.isNews(new, old)) sendView()
}

internal const val SyncPrefix = "sync."
