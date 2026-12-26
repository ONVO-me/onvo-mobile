package me.onvo.feature.chat.messages

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlinx.collections.immutable.toImmutableList
import kotlinx.datetime.TimeZone
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatLine
import me.onvo.domain.chats.ChatThreadState
import me.onvo.feature.chat.ME
import me.onvo.feature.chat.line
import me.onvo.feature.chat.message

class ChatRowsTest {
    private val rows = ChatRows("https://onvo.test", TimeZone.UTC)
    private val chat = ChatThreadState(ChatID.Direct("p-2"), viewer = ME, phase = ChatThreadState.Phase.Ready)

    private fun thread(vararg lines: ChatLine) = chat.copy(lines = lines.toList().toImmutableList())

    @Test
    fun theNewestMessageComesFirstAndHeadingsStandAboveTheirDay() {
        val thread =
            thread(
                line(message("1"), heading = ChatLine.Heading.Yesterday),
                line(message("2")),
                line(message("3"), heading = ChatLine.Heading.Today),
            )
        val keys = rows.of(thread, unread = "m2").map { it.key }
        assertEquals(listOf("m3", "day 2026-06-10", "m2", "unread", "m1", "day 2026-06-10", "intro"), keys)
    }

    @Test
    fun aRowKnowsItsDay() {
        val thread = thread(line(message("1"), heading = ChatLine.Heading.Yesterday), line(message("2")))
        val newest = rows.of(thread, null).first() as ChatRow.Message
        assertEquals(ChatLine.Heading.Yesterday, newest.day)
    }

    @Test
    fun theUpperEndSaysWhatIsAboveIt() {
        val one = thread(line(message("1")))
        assertEquals(ChatRow.Intro, rows.of(one, null).last())
        assertEquals(ChatRow.Older(hasFailed = false), rows.of(one.copy(hasOlder = true), null).last())
        assertEquals(ChatRow.Older(hasFailed = true), rows.of(one.copy(hasOlder = true, olderFailed = true), null).last())
    }

    @Test
    fun aMessageFromFarAboveStandsAloneOverAGap() {
        val thread = thread(line(message("9"))).copy(island = line(message("1")), hasOlder = true)
        assertEquals(listOf("m9", "gap", "m1", "older"), rows.of(thread, null).map { it.key })
    }

    @Test
    fun aNewMessageLeavesTheOthersAsTheyAre() {
        val first = line(message("1"))
        val before = rows.of(thread(first), null).first()
        val after = rows.of(thread(first, line(message("2"))), null)
        assertSame(before, after[1])

        val edited = rows.of(thread(line(message("1", body = "Changed"))), null).first()
        assertNotSame(before, edited)
        assertEquals("Changed", (edited as ChatRow.Message).content.text)
    }
}
