package me.onvo.design.controls

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class ToastCenterTest {
    private val time = TestTimeSource()
    private val center = ToastCenter(time)
    private val undo = Toast.Action("Undo") {}

    @Test
    fun `an empty message is not shown`() {
        center.info("  ")
        assertNull(center.current)
    }

    @Test
    fun `the same message again is one message that stays longer`() {
        val first = center.error("No connection")
        time += 2.seconds
        val again = center.error("No connection")
        assertEquals(first, again)
        assertEquals(2.6.seconds, center.timeLeft())
        center.advance()
        assertNull(center.current)
    }

    @Test
    fun `the last undo wins`() {
        var undone = ""
        center.success("Post deleted", Toast.Action("Undo") { undone = "first" })
        center.success("Post deleted", Toast.Action("Undo") { undone = "second" })
        center.current
            ?.action
            ?.perform
            ?.invoke()
        assertEquals("second", undone)
    }

    @Test
    fun `news waits a moment behind the current message`() {
        center.info("One")
        time += 1.seconds
        center.info("Two")
        assertEquals("One", center.current?.title)
        assertEquals(800.milliseconds, center.timeLeft())
        center.advance()
        assertEquals("Two", center.current?.title)
    }

    @Test
    fun `an undo stays long enough when others wait`() {
        center.success("Post deleted", undo)
        center.info("Two")
        assertEquals(4.seconds, center.timeLeft())
    }

    @Test
    fun `a burst keeps only the latest three`() {
        for (number in 1..6) center.info("News $number")
        val shown = mutableListOf<String?>()
        while (center.current != null) {
            shown += center.current?.title
            center.advance()
        }
        assertEquals(listOf<String?>("News 1", "News 4", "News 5", "News 6"), shown)
    }

    @Test
    fun `a message under a finger does not leave`() {
        center.info("One")
        center.hold()
        assertNull(center.timeLeft())
        center.release()
        assertEquals(2.6.seconds, center.timeLeft())
    }

    @Test
    fun `the finger does not hold the next message`() {
        center.info("One")
        center.info("Two")
        center.hold()
        center.dismiss()
        assertEquals("Two", center.current?.title)
        assertTrue(center.timeLeft() != null)
    }

    @Test
    fun `progress stays, updates in place and ends with its id`() {
        val id = center.progress("Uploading", 0.1f)
        assertNull(center.timeLeft())
        assertEquals(id, center.progress("Uploading", 0.7f, id))
        assertEquals(0.7f, center.current?.progress?.fraction)
        assertEquals(id, center.show(Toast("Uploaded", style = Toast.Style.Success, id = id)))
        assertEquals("Uploaded", center.current?.title)
        assertEquals(2.6.seconds, center.timeLeft())
    }

    @Test
    fun `progress gives way to news and comes back`() {
        val id = center.progress("Uploading", 0.1f)
        val news = center.info("New message")
        assertNotEquals(id, news)
        center.advance()
        assertEquals("New message", center.current?.title)
        center.progress("Uploading", 0.5f, id)
        center.advance()
        assertEquals(id, center.current?.id)
        assertEquals(0.5f, center.current?.progress?.fraction)
    }

    @Test
    fun `dismissing an old message leaves the current one alone`() {
        val old = center.info("One")
        center.advance()
        center.info("Two")
        center.dismiss(old)
        assertEquals("Two", center.current?.title)
    }
}
