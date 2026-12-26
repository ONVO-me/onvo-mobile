package me.onvo.play.room

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import me.onvo.play.contract.RoomChatTarget
import me.onvo.play.contract.RoomEvent
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.json.JSONValue
import me.onvo.play.json.RawJSON
import me.onvo.play.network.HTTPResponse
import me.onvo.play.network.OkHttpDialer
import me.onvo.play.network.PlayAPI
import me.onvo.play.network.PlayEndpoint
import me.onvo.play.network.PlayEnvironment
import me.onvo.play.network.PlayTransport
import me.onvo.play.network.RawServer
import okhttp3.OkHttpClient

/** A room with its real socket, clock and threads. Only the server is in the hands of the test. */
class RoomOverNetworkTests {
    private val scope = CoroutineScope(Dispatchers.Default)
    private val server = RawServer()
    private val tickets = AtomicInteger()
    private val resumes = AtomicInteger()
    private val log = CopyOnWriteArrayList<RoomEvent>()
    private val hasEnded = CompletableDeferred<Unit>()

    private val transport =
        PlayTransport { request ->
            if (request.url.endsWith("/resume")) resumes.incrementAndGet()
            HTTPResponse(200, "{\"data\":${Sample.ticket("t${tickets.incrementAndGet()}")}}")
        }

    @AfterTest
    fun cleanUp() {
        scope.cancel()
        server.close()
    }

    private val statuses get() = log.filterIsInstance<RoomEvent.Snapshot>().map { it.room.status }

    private suspend fun enter(
        quietLimit: Duration = 15.seconds,
        answerLimit: Duration = 10.seconds,
    ): RoomConnection {
        val environment = PlayEnvironment(transport, OkHttpDialer(OkHttpClient(), quietLimit, answerLimit))
        val api = PlayAPI(PlayEndpoint(server.url.replace("ws:", "http:").removeSuffix("/play/socket"), "test"), transport)
        return RoomAdmission(api, "grant", environment) {}.enter(RoomAdmission.Door.Join(Sample.ROOM), RawJSON.objectOf())
    }

    private fun collect(room: RoomConnection) {
        scope.launch {
            room.events.collect { log += it }
            hasEnded.complete(Unit)
        }
    }

    /** Lets the next connection in and returns the ticket it came with. */
    private fun admit(): Pair<RawServer.Peer, String?> {
        val peer = server.peer()
        assertEquals("onvo.v1.0001", peer.headers["sec-websocket-protocol"])
        val auth = JSONValue.parse(checkNotNull(peer.receive()).text)
        assertEquals("auth", auth["type"]?.string)
        peer.send(Sample.welcome())
        return peer to auth["ticket"]?.string
    }

    private fun RawServer.Peer.acknowledge(type: String) {
        while (true) {
            val frame = checkNotNull(receive()) { "The connection ended before $type" }
            if (frame.opcode != 1) continue
            val command = JSONValue.parse(frame.text)
            assertEquals(type, command["type"]?.string)
            return send("""{"type":"ack","id":${command["id"]?.raw?.text}}""")
        }
    }

    private suspend fun eventually(
        what: String,
        condition: () -> Boolean,
    ) {
        try {
            withTimeout(8000) { while (!condition()) delay(5) }
        } catch (error: TimeoutCancellationException) {
            throw AssertionError("Timed out waiting for $what: $statuses", error)
        }
    }

    private fun live(test: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(30_000) { test() } }

    @Test
    fun aCutConnectionComesBackWithANewTicket() = live {
        val entry = scope.async { enter() }
        val (first, ticket) = admit()
        assertEquals("t1", ticket)
        val room = entry.await()
        collect(room)
        first.send("""{"type":"event","from":"${Sample.OTHER}","name":"play","data":1.0}""")
        eventually("the event") { log.any { it is RoomEvent.Event && it.data.text == "1.0" } }

        first.socket.close()
        val (second, nextTicket) = admit()
        assertEquals("t2", nextTicket)
        eventually("the seat") { statuses.lastOrNull() == RoomSnapshot.Status.Connected && statuses.size > 1 }
        assertEquals(1, statuses.count { it == RoomSnapshot.Status.Reconnecting })
        assertEquals(1, resumes.get())

        val chat = scope.async { room.chat("back", RoomChatTarget.Room) }
        second.acknowledge("chat")
        chat.await()

        val end = scope.async { room.leave() }
        second.acknowledge("leave")
        end.await()
        hasEnded.await()
        assertEquals("left", room.snapshot().reason)
        assertTrue(second.sawTheEnd())
    }

    @Test
    fun aHalfOpenConnectionIsReplaced() = live {
        val entry = scope.async { enter(quietLimit = 300.milliseconds, answerLimit = 300.milliseconds) }
        val (first, _) = admit()
        collect(entry.await())
        // The first server takes everything and says nothing, like a path that lost its way back.
        thread(isDaemon = true) { runCatching { while (first.receive() != null) Unit } }
        val (second, ticket) = admit()
        thread(isDaemon = true) {
            runCatching {
                while (true) {
                    val frame = second.receive() ?: break
                    if (frame.opcode == 9) second.send(10, frame.payload)
                }
            }
        }
        assertEquals("t2", ticket)
        eventually("the seat") { statuses.lastOrNull() == RoomSnapshot.Status.Connected }
        // The second one answers, so it stays although the room is quiet.
        delay(1500)
        assertEquals(1, resumes.get())
        assertEquals(RoomSnapshot.Status.Connected, statuses.last())
    }

    @Test
    fun aNewNetworkIsUsedWithoutWaitingForTheOldOne() = live {
        val entry = scope.async { enter() }
        val (first, _) = admit()
        val room = entry.await()
        collect(room)
        thread(isDaemon = true) { runCatching { while (first.receive() != null) Unit } }

        val start = System.nanoTime()
        room.reconnectNow()
        val (_, ticket) = admit()
        val seconds = (System.nanoTime() - start) / 1e9
        assertEquals("t2", ticket)
        assertTrue(seconds < 5, "It took $seconds seconds")
        eventually("the seat") { statuses.lastOrNull() == RoomSnapshot.Status.Connected }
    }

    @Test
    fun aGameThatReadsLateLosesNothingAndDoesNotHoldUpCommands() = live {
        val entry = scope.async { enter() }
        val (peer, _) = admit()
        val room = entry.await()
        val count = 5_000
        for (index in 1..count) peer.send("""{"type":"event","from":"${Sample.OTHER}","name":"play","data":$index}""")
        val chat = scope.async { room.chat("still here", RoomChatTarget.Room) }
        peer.acknowledge("chat")
        chat.await()

        collect(room)
        eventually("every event") { log.count { it is RoomEvent.Event } == count }
        assertEquals((1..count).map { "$it" }, log.filterIsInstance<RoomEvent.Event>().map { it.data.text })
        assertEquals(0, resumes.get())
    }

    @Test
    fun whoGivesUpWaitingLeavesNoConnectionBehind() = live {
        val entry = scope.async { enter() }
        val peer = server.peer()
        checkNotNull(peer.receive())
        entry.cancelAndJoin()
        assertTrue(peer.sawTheEnd())
    }

    @Test
    fun aRoomThatEndsIsNotResumed() = live {
        val entry = scope.async { enter() }
        val (peer, _) = admit()
        collect(entry.await())
        val reason = "kicked".encodeToByteArray()
        peer.send(8, byteArrayOf((4003 shr 8).toByte(), 4003.toByte()) + reason)
        hasEnded.await()
        val last = log.filterIsInstance<RoomEvent.Snapshot>().last().room
        assertEquals(RoomSnapshot.Status.Closed to "kicked", last.status to last.reason)
        assertEquals(0, resumes.get())
    }
}
