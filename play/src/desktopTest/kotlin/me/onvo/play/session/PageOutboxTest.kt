package me.onvo.play.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.play.session.PageOutbox.Kind

@OptIn(ExperimentalCoroutinesApi::class)
class PageOutboxTest {
    private val outbox = PageOutbox()

    private fun moves(
        from: String,
        name: String? = null,
    ) = Kind.Motion(from, name)

    @Test
    fun `an awake page gets everything in order`() = runTest {
        outbox.add(Kind.View, "v1")
        outbox.add(Kind.News, "e1")
        outbox.add(Kind.View, "v2")
        outbox.add(moves("a"), "m1")
        outbox.add(moves("a"), "m2")
        assertEquals(listOf("v1", "e1", "v2", "m1", "m2"), outbox.take())
    }

    @Test
    fun `a sleeping page catches up`() = runTest {
        outbox.add(Kind.Focus, "blur")
        outbox.add(Kind.View, "v1")
        outbox.setSuspended(true)
        outbox.add(moves("a"), "a1")
        outbox.add(Kind.News, "e1")
        outbox.add(moves("a", "car"), "a-car")
        outbox.add(moves("b"), "b1")
        outbox.add(Kind.View, "v2")
        outbox.add(Kind.Answer, "ack")
        outbox.add(moves("a"), "a2")
        outbox.add(Kind.Setting("sound"), "sound")
        outbox.add(Kind.News, "e2")
        outbox.add(Kind.Focus, "focus")
        val reader = async { outbox.take() }
        runCurrent()
        assertFalse(reader.isCompleted, "it sleeps")
        outbox.setSuspended(false)
        assertEquals(listOf("v2", "sound", "e1", "ack", "e2", "a-car", "b1", "a2", "focus"), reader.await())
    }

    @Test
    fun `what waited before the sleep is reduced as well`() = runTest {
        for (version in 1..3) outbox.add(Kind.View, "v$version")
        outbox.add(Kind.News, "e")
        outbox.setSuspended(true)
        outbox.setSuspended(false)
        assertEquals(listOf("v3", "e"), outbox.take())
    }

    @Test
    fun `only so much is held and answers stay`() = runTest {
        outbox.setSuspended(true)
        outbox.add(Kind.Answer, "ack")
        repeat(300) { outbox.add(Kind.News, "${it % 10}" + "x".repeat(1023)) }
        outbox.add(Kind.View, "view")
        outbox.setSuspended(false)
        val seen = outbox.take().orEmpty()
        assertEquals(258, seen.size)
        assertEquals(listOf("view", "ack"), seen.take(2))
        assertEquals('4', seen[2].first(), "the oldest 44 are gone")
        assertEquals('9', seen.last().first())
    }

    @Test
    fun `a page that keeps asking in its sleep cannot fill the memory`() = runTest {
        outbox.setSuspended(true)
        outbox.add(Kind.News, "news")
        repeat(10) { outbox.add(Kind.Answer, "$it" + "x".repeat(100 * 1024)) }
        outbox.setSuspended(false)
        assertEquals(listOf("n", "8", "9"), outbox.take()?.map { it.take(1) })
    }

    @Test
    fun `a page that falls behind gets the newest state`() = runTest {
        repeat(5000) {
            outbox.add(Kind.View, "view $it")
            outbox.add(moves("a"), "move $it")
            if (it % 1000 == 0) outbox.add(Kind.News, "event $it")
        }
        outbox.add(Kind.Answer, "ack")
        val expected = listOf("view 4999") + (0..4).map { "event ${it * 1000}" } + listOf("ack", "move 4999")
        assertEquals(expected, outbox.take())
        // It has caught up, so every step counts again.
        outbox.add(Kind.View, "a")
        outbox.add(Kind.View, "b")
        assertEquals(listOf("a", "b"), outbox.take())
    }

    @Test
    fun `nothing of the old room or page arrives`() = runTest {
        outbox.setSuspended(true)
        outbox.add(Kind.News, "old")
        outbox.add(moves("a"), "old")
        outbox.add(Kind.Answer, "ack")
        outbox.forgetRoom()
        outbox.setSuspended(false)
        assertEquals(listOf("ack"), outbox.take())
        outbox.add(Kind.View, "old page")
        outbox.clear()
        outbox.add(Kind.View, "new page")
        assertEquals(listOf("new page"), outbox.take())
    }

    @Test
    fun `it ends for its reader`() = runTest {
        val reader = async { outbox.take() }
        runCurrent()
        outbox.finish()
        assertNull(reader.await())
        outbox.add(Kind.View, "late")
        assertNull(outbox.take())
        assertTrue(reader.isCompleted)
    }
}
