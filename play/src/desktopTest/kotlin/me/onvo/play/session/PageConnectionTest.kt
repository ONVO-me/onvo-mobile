package me.onvo.play.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.play.contract.RoomEvent
import me.onvo.play.contract.SessionEvent

/** The way between a session and a port: pace, pressure and the end of a page. */
@OptIn(ExperimentalCoroutinesApi::class)
class PageConnectionTest {
    private class FakePort(
        private val test: TestScope,
    ) : PagePort {
        override var onMessage: ((String, Boolean) -> Unit)? = null
        val batches = mutableListOf<Pair<Long, List<String>>>()
        val gate = Gate()
        var failure: Exception? = null
        val messages get() = batches.flatMap { it.second }

        override suspend fun send(messages: List<String>) {
            failure?.let { throw it }
            batches += test.currentTime to messages
            gate.pass()
        }

        fun say(
            text: String,
            gesture: Boolean = false,
        ) = assertNotNull(onMessage)(text, gesture)
    }

    private fun TestScope.inRoom(): Pair<SessionBench, FakeRoom> {
        val bench = SessionBench(this, listens = false)
        val room = FakeRoom(roomFixture(host = "other"))
        bench.enter(room)
        return bench to room
    }

    private fun move(value: Int) = RoomEvent.Signal("other", "play", json("$value"))

    @Test
    fun `one batch per frame and the first at once`() = runTest {
        val (bench, room) = inRoom()
        val port = FakePort(this)
        bench.session.connect(port)
        runCurrent()
        assertEquals(listOf(0L), port.batches.map { it.first })
        assertTrue(port.messages.single().startsWith("""{"type":"view""""))
        port.say("""{"type":"ready"}""")
        repeat(40) {
            room.say(move(it))
            advanceTimeBy(4)
        }
        advanceTimeBy(100)
        assertEquals((0 until 40).map { """{"type":"signal","from":"other","payload":$it}""" }, port.messages.drop(1))
        assertTrue(port.batches.zipWithNext().all { (a, b) -> b.first - a.first >= 16 })
    }

    @Test
    fun `a busy page gets the newest state when it is done`() = runTest {
        val (bench, room) = inRoom()
        val port = FakePort(this)
        bench.session.connect(port)
        port.gate.hold()
        runCurrent()
        repeat(3000) { version ->
            room.change { it.copy(version = version) }
            room.say(move(version))
        }
        advanceTimeBy(5000)
        assertEquals(1, port.batches.size, "never a second one meanwhile")
        port.gate.release()
        runCurrent()
        val caughtUp = port.batches[1].second
        assertEquals(2, caughtUp.size)
        assertTrue(""""version":2999""" in caughtUp[0])
        assertEquals("""{"type":"signal","from":"other","payload":2999}""", caughtUp[1])
    }

    @Test
    fun `a new document gets a fresh view and nothing else`() = runTest {
        val (bench, room) = inRoom()
        val first = FakePort(this)
        val connection = bench.session.connect(first)
        first.gate.hold()
        runCurrent()
        val sayAsFirst = assertNotNull(first.onMessage)
        room.say(RoomEvent.Event("other", "play", json("1"), isPrivate = false))
        connection.close()
        connection.close()
        assertNull(first.onMessage)
        val second = FakePort(this)
        bench.session.connect(second)
        first.gate.release()
        advanceTimeBy(100)
        assertEquals(1, first.batches.size)
        assertEquals(1, second.messages.size)
        second.say("""{"type":"ready"}""")
        // A late message through the port of the page that is gone.
        connection.close()
        sayAsFirst("""{"type":"failure"}""", false)
        runCurrent()
        assertEquals(1, bench.app.count { it is SessionEvent.Ready })
        assertEquals(0, bench.app.count { it is SessionEvent.Failed })
        assertEquals(emptyList(), room.calls, "the room stays")
    }

    @Test
    fun `a broken port ends the page and the end of the session ends the port`() = runTest {
        val (bench, _) = inRoom()
        val broken = FakePort(this).apply { failure = IllegalStateException("destroyed") }
        bench.session.connect(broken)
        runCurrent()
        assertNull(broken.onMessage)

        val port = FakePort(this)
        bench.session.connect(port)
        runCurrent()
        bench.session.setPageSuspended(true)
        bench.session.close()
        advanceTimeBy(1000)
        assertEquals(1, port.batches.size)
    }
}
