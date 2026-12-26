package me.onvo.shared.cards.share

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.GroupChat
import me.onvo.domain.people.Author

class RecipientTest {
    private val maya = Author(id = "2", username = "maya")
    private val stranger = Author(id = "9001", username = "new_face")

    private fun group(
        id: String,
        name: String,
        day: Int,
    ) = GroupChat(
        groupId = id,
        name = name,
        muted = false,
        unread = 0,
        count = 3,
        avatarUrls = persistentListOf(),
        mentionId = null,
        sender = null,
        updatedAt = Instant.fromEpochSeconds(day * 86_400L),
        lastMessage = null,
    )

    @Test
    fun `groups come by their latest message and suggestions last`() {
        val list =
            Recipient.suggested(
                listOf(group("a", "Old", 1), group("b", "New", 5)),
                emptyList(),
                listOf(maya, stranger, maya),
                me = null,
            )
        assertEquals(listOf(ChatID.Group("b"), ChatID.Group("a"), ChatID.Direct("2"), ChatID.Direct("9001")), list.map { it.id })
    }

    @Test
    fun `the own account is never offered`() {
        val me = Author(id = "1", username = "me")
        assertEquals(listOf(ChatID.Direct("2")), Recipient.matches("m", emptyList(), listOf(me, maya), me = "1").map { it.id })
    }

    @Test
    fun `groups come before people in a search`() {
        val found = Recipient.matches("DUN", listOf(group("a", "Dungeon crew", 1), group("b", "Family", 2)), listOf(maya), me = null)
        assertEquals(listOf("Dungeon crew", maya.name), found.map { it.name })
    }

    @Test
    fun `the search text loses its at sign`() {
        assertEquals("maya", Recipient.query(" @maya "))
        assertNull(Recipient.query("@"))
        assertNull(Recipient.query("  "))
    }
}
