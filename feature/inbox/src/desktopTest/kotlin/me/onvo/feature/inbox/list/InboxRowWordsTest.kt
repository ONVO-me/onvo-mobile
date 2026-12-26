package me.onvo.feature.inbox.list

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import me.onvo.domain.chats.ChatDraft
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.InboxEntry
import me.onvo.domain.chats.OutboxState
import me.onvo.domain.posts.PostMedia
import me.onvo.feature.inbox.ME
import me.onvo.feature.inbox.direct
import me.onvo.feature.inbox.entry
import me.onvo.feature.inbox.group
import me.onvo.feature.inbox.message
import me.onvo.feature.inbox.question
import me.onvo.feature.inbox.room
import me.onvo.navigation.Route

class InboxRowWordsTest {
    private fun words(
        entry: InboxEntry,
        language: String = "en",
    ) = InboxRowWords.of(InboxRowState(entry, ME), language)

    private fun preview(entry: InboxEntry) = words(entry).preview.filterNot { it == '\u2068' || it == '\u2069' }

    @Test
    fun `the second line says who wrote what`() {
        assertEquals("You · Hi there", preview(entry(direct("2", last = message(ME, "Hi\nthere")))))
        assertEquals("Omar · Hi", preview(entry(group("7", last = message("3", "Hi"), sender = "Omar"))))
        assertEquals("Message deleted", preview(entry(direct("2", last = message(ME, null).copy(removed = true)))))
        assertEquals("6 members", preview(entry(group("7", count = 6))))
    }

    @Test
    fun `what comes without words has a name`() {
        fun line(media: PostMedia) = preview(InboxEntry.Received(question("1", body = " ").copy(media = media)))
        assertEquals("Photo", line(PostMedia.Image("https://cdn.onvo.me/a.webp")))
        assertEquals("Song · Halo", line(PostMedia.Song("1", "Halo")))
        assertTrue("Slipstream" in line(PostMedia.Game(room)))
        assertTrue("Slipstream" in preview(entry(direct("2", last = message("2", null, game = room)))))
        assertEquals("Replied to a story", preview(entry(direct("2", last = message("2", null).copy(isStoryReply = true)))))
    }

    @Test
    fun `a hidden question leaks nothing, not even to TalkBack`() {
        val words = words(InboxEntry.Received(question("3", body = "awful words", isFlagged = true)))
        assertFalse("awful" in words.preview || "awful" in words.spoken)
    }

    @Test
    fun `what did not leave this device comes before the last message`() {
        val outbox = OutboxState().let { it.copy(drafts = it.drafts.put(ChatID.Direct("2"), ChatDraft(text = "See you\nat nine"))) }
        val words = InboxRowWords.of(InboxRowState.of(entry(direct("2")), outbox, ME), "en")
        assertEquals("Draft" to "See you at nine", words.lead to words.preview)
        val share = InboxEntry.Direct(direct("2"), isShare = true)
        assertNull(InboxRowState.of(share, outbox, ME).unsent, "A shared game is not the place to go on writing")
    }

    @Test
    fun `a muted chat stays quiet`() {
        val chat = direct("2", unread = 3)
        assertTrue(InboxRowState(entry(chat)).isUnread)
        val muted = entry(chat.copy(muted = true))
        assertFalse(InboxRowState(muted).isUnread)
        assertTrue("Muted" in words(muted).spoken)
    }

    @Test
    fun `an own message knows whether it was read`() {
        assertEquals(true, InboxRowState(entry(direct("2", last = message(ME, "Hi").copy(isSeen = true)))).wasRead)
        assertEquals(false, InboxRowState(entry(direct("2", last = message(ME, "Hi")))).wasRead)
        assertNull(InboxRowState(entry(direct("2"))).wasRead)
    }

    @Test
    fun `the page beside the list marks its own row`() {
        val row = entry(direct("2"))
        assertTrue(row.isOn(Route.Direct("user2")))
        assertTrue(row.isOn(Route.Direct("2")), "A push knows only the ID")
        assertFalse(row.isOn(Route.Direct("3")) || row.isOn(Route.Group("2")) || row.isOn(null))
        assertTrue(entry(group("7")).isOn(Route.GroupInfo("7")))
        assertFalse(InboxEntry.Direct(direct("2"), isShare = true).isOn(Route.Direct("2")), "One chat can have many shares")
    }
}
