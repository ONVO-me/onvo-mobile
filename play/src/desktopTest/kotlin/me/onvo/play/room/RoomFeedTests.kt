package me.onvo.play.room

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import me.onvo.play.contract.RoomEvent
import me.onvo.play.json.RawJSON

class RoomFeedTests {
    private fun event(number: Int) = RoomEvent.Event("a", "play", RawJSON.of(number), isPrivate = false)

    private fun signal(number: Int) = RoomEvent.Signal("a", "pose", RawJSON.of(number))

    @Test
    fun aSlowReaderLosesSignalsOnly() = runTest {
        val feed = RoomFeed()
        val all = List(RoomFeed.MAX_WAITING, ::signal)
        all.forEach(feed::send)
        feed.send(event(1))
        feed.send(signal(-1))
        feed.send(event(2))
        feed.finish()
        feed.send(event(3))
        assertEquals(all + event(1) + event(2), feed.events.toList())
    }

    @Test
    fun keepsTheOrderWhileBothSidesAreBusy() = runTest {
        val feed = RoomFeed()
        withContext(Dispatchers.Default) {
            launch {
                for (number in 0 until 5000) feed.send(event(number))
                feed.finish()
            }
            assertEquals(List(5000, ::event), feed.events.toList())
        }
    }

    @Test
    fun nothingIsKeptForAReaderThatIsGone() = runTest {
        val feed = RoomFeed()
        feed.send(event(1))
        feed.send(event(2))
        assertEquals(event(1), feed.events.first())
        feed.send(event(3))
        assertEquals(emptyList(), feed.events.toList())
    }
}
