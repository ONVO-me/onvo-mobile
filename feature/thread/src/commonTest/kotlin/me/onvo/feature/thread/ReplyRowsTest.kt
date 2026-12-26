package me.onvo.feature.thread

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Clock
import me.onvo.domain.posts.PendingReply
import me.onvo.domain.posts.PostThread
import me.onvo.testkit.posts.SamplePosts

class ReplyRowsTest {
    private val samples = SamplePosts()
    private val thread = PostThread.of(samples.text).merge(samples.replies)

    private fun pending(parent: String) = PendingReply("p", "1", parent, "On its way", samples.me, Clock.System.now())

    private fun ReplyRows.ids() = rows.map { it.id }

    @Test
    fun `answers follow what they answer and a long branch waits`() {
        val rows = ReplyRows.of(thread)
        assertEquals(listOf("21", "22", "23", "24", "25", "26"), rows.ids())
        assertEquals(ReplyLine.Below(4, isOpen = false), rows.rows.last().below)
        assertEquals(ReplyLine.Below(2, isOpen = true), rows.rows.first().below)
        assertNull(rows.rows[3].below)
    }

    @Test
    fun `the reader opens and closes a branch`() {
        val rows = ReplyRows.of(thread, turned = setOf("21", "26"))
        assertEquals(listOf("21", "24", "25", "26", "27", "28", "29", "30"), rows.ids())
    }

    @Test
    fun `a wanted reply opens its branch and is never behind show more`() {
        val rows = ReplyRows.of(thread, limit = 1, wanted = setOf("30"))
        assertEquals(listOf("21", "22", "23", "26", "27", "28", "29", "30"), rows.ids())
        assertEquals(2, rows.hidden)
    }

    @Test
    fun `lines lead to the answers that are still to come`() {
        val rows = ReplyRows.of(thread, turned = setOf("26")).rows.associateBy { it.id }
        val first = rows.getValue("26")
        assertEquals(true, first.leadsDown(0))
        assertEquals(true, rows.getValue("27").leadsDown(0), "28 is another answer to 26")
        assertEquals(false, rows.getValue("27").leadsDown(1))
        assertEquals(false, rows.getValue("28").leadsDown(0))
        assertEquals(true, rows.getValue("28").leadsDown(1))
        assertEquals(0, rows.getValue("30").rails)
        assertEquals(0, rows.getValue("24").rails)
    }

    @Test
    fun `the order concerns the answers to the post only`() {
        assertEquals(listOf("26", "25", "24", "21", "22", "23"), ReplyRows.of(thread, sort = ReplySort.Newest).ids())
        // 27 and 28 have more likes than their parent, but they stay below it.
        assertEquals("26", ReplyRows.of(thread, sort = ReplySort.Top).ids().first())
    }

    @Test
    fun `an unsent reply is always there`() {
        assertEquals("p", ReplyRows.of(thread, listOf(pending("1")), limit = 1).ids().last())
        assertEquals("p", ReplyRows.of(thread, listOf(pending("1")), ReplySort.Newest).ids().first())
        assertEquals(listOf("26", "27", "28", "29", "30", "p"), ReplyRows.of(thread, listOf(pending("30"))).ids().takeLast(6))
    }
}
