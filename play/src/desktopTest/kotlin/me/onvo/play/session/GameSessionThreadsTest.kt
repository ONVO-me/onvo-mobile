package me.onvo.play.session

import java.util.concurrent.CopyOnWriteArrayList
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import me.onvo.play.contract.PlayGame
import me.onvo.play.contract.RoomChatTarget
import me.onvo.play.contract.RoomCommand
import me.onvo.play.contract.RoomEvent
import me.onvo.play.contract.RoomJoinOptions
import me.onvo.play.contract.RoomLink
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.SessionEvent
import me.onvo.play.json.JSONSlices
import me.onvo.play.json.RawJSON

/** The order holds on real threads too, where a single lucky run would prove nothing. */
class GameSessionThreadsTest {
    /** A room with a thread of its own, like the real one, that answers whenever it likes. */
    private class ThreadedRoom : RoomLink {
        private val inner = FakeRoom(roomFixture())
        private val thread = Dispatchers.Default.limitedParallelism(1)
        private val output = Channel<RoomEvent>(Channel.UNLIMITED)
        val calls = CopyOnWriteArrayList<String>()
        private var room = inner.room

        override val id get() = "room"
        override val events: Flow<RoomEvent> = output.receiveAsFlow()

        private suspend fun record(call: String) = withContext(thread) {
            calls += call
            if (Random.nextInt(4) == 0) delay(1)
        }

        override suspend fun snapshot(): RoomSnapshot = withContext(thread) { room }

        override suspend fun send(
            name: String,
            data: RawJSON,
            to: String?,
        ) = record("$data")

        override suspend fun signal(
            name: String,
            data: RawJSON,
            toGroup: Boolean,
        ): Boolean {
            record("$data")
            return true
        }

        override suspend fun setState(
            state: RawJSON,
            expecting: Int?,
        ) = withContext(thread) {
            room = room.copy(version = room.version + 1, state = state)
            output.trySend(RoomEvent.Snapshot(room))
            Unit
        }

        override suspend fun perform(command: RoomCommand) = Unit

        override suspend fun chat(
            text: String,
            to: RoomChatTarget,
        ) = Unit

        override suspend fun sync(
            name: String,
            data: RawJSON,
            toGroup: Boolean,
        ) = true

        override suspend fun documents(collection: String) = inner.documents

        override suspend fun voiceAccess() = inner.voiceAccess()

        override suspend fun reconnectNow() = Unit

        override suspend fun leave() = record("leave")
    }

    private class Port : PagePort {
        override var onMessage: ((String, Boolean) -> Unit)? = null
        val messages = CopyOnWriteArrayList<String>()

        fun say(text: String) = assertNotNull(onMessage)(text, false)

        override suspend fun send(messages: List<String>) = withContext(Dispatchers.IO) {
            this@Port.messages += messages
            Unit
        }
    }

    /** A running game in a room, and the name of its session as the page knows it. */
    private fun play(work: suspend CoroutineScope.(GameSession, Port, ThreadedRoom, String) -> Unit) = runBlocking(Dispatchers.Default) {
        withTimeout(60.seconds) {
            val room = ThreadedRoom()
            val game = PlayGame(id = "moss", title = "Moss", online = true)
            val session = GameSession(game, FakeService { room }, FakeDocuments("device"), FakeSolo(null))
            val port = Port()
            session.joinRoom("room", RoomJoinOptions())
            val connection = session.connect(port)
            eventually { port.messages.isNotEmpty() }
            port.say("""{"type":"ready"}""")
            session.events.first { it is SessionEvent.Ready }
            val view = assertNotNull(JSONSlices(port.messages.first())["payload"])
            work(session, port, room, assertNotNull(JSONSlices(view).string("session")))
            connection.close()
            session.close()
            assertEquals("leave", room.calls.last())
        }
    }

    private suspend fun eventually(condition: () -> Boolean) {
        while (!condition()) delay(1)
    }

    @Test
    fun `events and movement reach the room in the order of the game`() = repeat(20) {
        play { _, port, room, session ->
            val sent = mutableListOf<String>()
            for (value in 1..44) {
                port.say("""{"id":$value,"type":"event","session":"$session","payload":{"data":$value}}""")
                sent += "$value"
                // The bucket for movement has four.
                if (value % 11 == 0) {
                    port.say("""{"type":"signal","session":"$session","payload":"$value"}""")
                    sent += "\"$value\""
                }
            }
            eventually { room.calls.size == sent.size }
            assertEquals(sent, room.calls.toList())
        }
    }

    @Test
    fun `a saved world is seen before its answer`() = repeat(20) {
        play { _, port, _, session ->
            for (version in 0 until 45) {
                val id = version + 1
                port.say("""{"id":$id,"type":"save","session":"$session","version":$version,"payload":$version}""")
                eventually { ack(id) in port.messages }
                val before = port.messages.takeWhile { it != ack(id) }
                assertTrue(before.any { "\"version\":$id,\"online\"" in it }, "save $id")
            }
        }
    }

    @Test
    fun `calls from the app keep their order while the page floods`() = play { session, port, _, _ ->
        val flood = launch { repeat(20_000) { port.say("""{"id":$it,"type":"nonsense"}""") } }
        repeat(100) {
            // A page that is behind may miss the first one, but never the last.
            val newest = it % 2 == 0
            session.setFocus(!newest)
            session.setFocus(newest)
            val expected = """{"type":"focus","active":$newest}"""
            eventually { port.messages.lastOrNull { message -> "\"focus\"" in message } == expected }
        }
        flood.join()
    }
}
