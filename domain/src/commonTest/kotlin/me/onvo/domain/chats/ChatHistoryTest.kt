package me.onvo.domain.chats

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.toImmutableList

class ChatHistoryTest {
    private fun page(
        ids: IntRange,
        cursor: String?,
        revision: String = "a",
        body: String = "Hi",
    ) = ChatPage(
        items = ids.reversed().map { message("$it", body = body, at = at(it)) }.toImmutableList(),
        cursor = cursor,
        hasMore = cursor != null,
        revision = revision,
    )

    private fun loaded(): ChatHistory {
        val newest = ChatHistory().replacedWith(listOf(page(71..100, "c71")))
        return assertNotNull(newest.withOlder(page(41..70, "c41"), askedAt = newest))
    }

    @Test
    fun newMessagesKeepTheHistory() {
        val history = assertNotNull(loaded().refreshed(page(73..102, "c73")))
        assertEquals((41..102).map(Int::toString), history.messages.map { it.id })
        assertEquals("c41", history.cursor)
    }

    @Test
    fun aGapReplacesEverything() {
        val history = assertNotNull(loaded().refreshed(page(171..200, "c171")))
        assertEquals("171", history.messages.first().id)
        assertEquals("c171", history.cursor)
    }

    @Test
    fun anEditFurtherUpAsksForMorePages() {
        val history = loaded()
        val first = page(71..100, "c71", "b", "new")
        assertNull(history.refreshed(first))
        assertFalse(history.reaches(listOf(first)))
        val second = page(21..70, "c21", "b", "new")
        assertTrue(history.reaches(listOf(first, second)))
        val next = history.replacedWith(listOf(first, second))
        assertEquals(setOf<String?>("new"), next.messages.map { it.body }.toSet())
        assertEquals("c21", next.cursor)
    }

    @Test
    fun aLateOlderPageIsThrownAway() {
        val history = loaded()
        assertNull(history.withOlder(page(11..40, null), askedAt = history.copy(cursor = "c71")), "Another cursor")
        assertNull(history.withOlder(page(11..40, null), askedAt = history.copy(revision = "b")), "Changed meanwhile")
        assertNull(history.withOlder(page(11..40, null, revision = "b"), askedAt = history), "A newer page")
        assertFalse(assertNotNull(history.withOlder(page(11..40, null), askedAt = history)).hasMore)
    }

    @Test
    fun timeDecidesTheOrder() {
        val items = listOf(message("3", at = at(9)), message("90", at = at(5)), message("4", at = at(5)))
        val history = ChatHistory().replacedWith(listOf(ChatPage(items.toImmutableList(), null, false, null)))
        assertEquals(listOf("4", "90", "3"), history.messages.map { it.id }, "Equal times keep the order of the server")
    }

    @Test
    fun aMessageInTwoPagesIsOneRow() {
        val newest = ChatHistory().replacedWith(listOf(page(71..100, "c71")))
        val history = assertNotNull(newest.withOlder(page(60..75, "c60"), askedAt = newest))
        assertEquals((60..100).map(Int::toString), history.messages.map { it.id })
    }
}
