package me.onvo.play.session

import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class PageInboxTest {
    @Test
    fun `a flood cannot fill the memory`() {
        val inbox = PageInbox()
        val admitted = (0 until 5000).mapNotNull { inbox.admit("{}", gesture = false) }
        assertEquals(PageInbox.MaxWaiting, admitted.size)
        inbox.took(admitted[0])
        assertNotNull(inbox.admit("{}", gesture = false))
        assertNull(inbox.admit("{}", gesture = false))
    }

    @Test
    fun `size is counted in bytes`() {
        val inbox = PageInbox()
        assertNull(inbox.admit("é".repeat(PageInbox.MaxMessageBytes / 2 + 1), gesture = false))
        assertNull(inbox.admit("x".repeat(PageInbox.MaxMessageBytes + 1), gesture = false))
        val large = (0 until 6).mapNotNull { inbox.admit("é".repeat(PageInbox.MaxMessageBytes / 2), gesture = false) }
        assertEquals(4, large.size)
        assertNull(inbox.admit("x", gesture = false))
    }

    @Test
    fun `messages know their page and nothing follows the end`() {
        val inbox = PageInbox()
        inbox.startPage()
        val first = inbox.admit("1", gesture = true)
        val next = inbox.startPage()
        val second = inbox.admit("2", gesture = false)
        assertEquals(next - 1, first?.page)
        assertEquals(next, second?.page)
        inbox.finish()
        assertNull(inbox.admit("3", gesture = false))
    }

    @Test
    fun `counting survives many threads`() {
        val inbox = PageInbox()
        List(8) {
            thread { repeat(5000) { inbox.admit("message", gesture = false)?.let(inbox::took) } }
        }.forEach { it.join() }
        assertEquals(PageInbox.MaxWaiting, (0 until 5000).count { inbox.admit("{}", gesture = false) != null })
    }
}
