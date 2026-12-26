package me.onvo.data.live

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.time.Duration.Companion.seconds
import me.onvo.domain.live.AccountCounts
import me.onvo.domain.live.AccountTopics

/** A stream recorded from the real API. */
class RecordedStreamTest {
    @Test
    fun theStreamOfAnAccount() {
        val bytes = assertNotNull(javaClass.getResourceAsStream("/fixtures/events/account-stream.txt")).use { it.readBytes() }
        val reader = AccountEventReader()
        val events = EventStreamParser().feed(bytes).mapNotNull(reader::read)
        assertEquals(AccountEvent.Ready(30.seconds), events.first())
        assertContains(events, AccountEvent.Changed(AccountTopics.DirectMessages))
        assertContains(events, AccountEvent.Counts(AccountCounts(unreadMessages = 6, unreadNotifications = 1, questions = 1)))
    }
}
