package me.onvo.feature.chat.messages

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import me.onvo.domain.chats.ChatLine
import me.onvo.feature.chat.ME
import me.onvo.feature.chat.line
import me.onvo.feature.chat.message

class UnreadMarkTest {
    private fun next(
        current: String?,
        vararg lines: ChatLine,
        isReading: Boolean = false,
        isOpening: Boolean = false,
    ) = UnreadMark.next(current, lines.toList(), isReading, isOpening)

    private val read = line(message("1"))
    private val news = line(message("2", seen = false))
    private val more = line(message("3", seen = false))

    @Test
    fun itStandsAboveTheFirstUnreadMessage() {
        assertEquals("m2", next(null, read, news, more, isOpening = true))
        assertNull(next(null, read, isOpening = true))
    }

    @Test
    fun theFreshAnswerReplacesWhatTheSavedCopySaid() = assertNull(next("m2", read, line(message("2")), isOpening = true))

    @Test
    fun itStaysWhileSomebodyReads() {
        assertEquals("m2", next("m2", read, line(message("2")), isReading = true))
        assertNull(next(null, read, news, isReading = true))
        assertEquals("m2", next("m2", read, news, more))
    }

    @Test
    fun itMovesOnForNewsAfterEverythingWasRead() = assertEquals("m3", next("m2", read, line(message("2")), more))

    @Test
    fun ownAndUnsentMessagesAreNoNews() {
        val own = line(message("4", from = ME, seen = false))
        val gone = line(message("5", seen = false).unsent())
        assertNull(next(null, read, own, gone))
    }
}
