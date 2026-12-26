package me.onvo.play.room

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import me.onvo.play.json.RawJSON
import me.onvo.play.room.SignalPacer.Decision

class SignalPacerTests {
    private val pacer = SignalPacer()

    private fun item(
        name: String,
        value: Int = 0,
        compact: Boolean = true,
        scope: String? = null,
    ) = SignalPacer.Item(name, RawJSON.of(value), scope, compact)

    @Test
    fun movementFollowsTheRateOfTheRoom() {
        var sent = 0
        // A 120 Hz renderer in a room with 30 updates a second, over two seconds.
        for (frame in 0 until 240) {
            val now = (frame * 8333).microseconds
            if (pacer.offer(item("move", frame), now, 30.0) == Decision.Send) sent += 1
            if (pacer.wait != null && pacer.next(now, 30.0) != null) sent += 1
        }
        assertTrue(sent in 58..62, "$sent")
    }

    @Test
    fun theLatestValueWaitsAndKeepsItsPlace() {
        assertEquals(Decision.Send, pacer.offer(item("a", 1), Duration.ZERO, 10.0))
        assertEquals(Decision.Queued, pacer.offer(item("a", 2), Duration.ZERO, 10.0))
        assertEquals(100.milliseconds, pacer.wait)
        assertEquals(Decision.Queued, pacer.offer(item("b", 1), Duration.ZERO, 10.0))
        assertEquals(Decision.Queued, pacer.offer(item("a", 3), Duration.ZERO, 10.0))
        assertEquals(item("a", 3), pacer.next(100.milliseconds, 10.0))
        assertEquals(100.milliseconds, pacer.wait)
        assertEquals(item("b", 1), pacer.next(200.milliseconds, 10.0))
        assertNull(pacer.wait)
    }

    @Test
    fun fourStreamsMayWait() {
        pacer.offer(item("first"), Duration.ZERO, 10.0)
        for (name in listOf("a", "b", "c")) assertEquals(Decision.Queued, pacer.offer(item(name), Duration.ZERO, 10.0))
        assertEquals(Decision.Queued, pacer.offer(item("a", scope = "group"), Duration.ZERO, 10.0), "A group stream is a stream of its own")
        assertEquals(Decision.Dropped, pacer.offer(item("d"), Duration.ZERO, 10.0))
        assertEquals(Decision.Queued, pacer.offer(item("c", 9), Duration.ZERO, 10.0))
    }

    @Test
    fun plainSignalsMayComeInBursts() {
        repeat(30) { assertEquals(Decision.Send, pacer.offer(item("s", it, compact = false), Duration.ZERO, 15.0)) }
        assertEquals(Decision.Queued, pacer.offer(item("s", 31, compact = false), Duration.ZERO, 15.0))
        assertEquals(34.milliseconds, pacer.wait, "One raw credit comes back every thirtieth of a second")
        assertNull(pacer.next(10.milliseconds, 15.0))
        assertEquals(item("s", 31, compact = false), pacer.next(34.milliseconds, 15.0))
    }

    @Test
    fun anIdleStreamSavesUpOneUpdateOnly() {
        pacer.offer(item("a", 0), Duration.ZERO, 10.0)
        assertEquals(Decision.Send, pacer.offer(item("a", 1), 10.seconds, 10.0))
        assertEquals(Decision.Send, pacer.offer(item("a", 2), 10.seconds, 10.0))
        assertEquals(Decision.Queued, pacer.offer(item("a", 3), 10.seconds, 10.0))
    }
}
