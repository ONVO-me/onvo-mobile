package me.onvo.domain.chats

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChatPresenceTest {
    private val presence = ChatPresence()
    private val first = ChatID.Direct("1")
    private val second = ChatID.Group("2")

    @Test
    fun theNextChatMayComeBeforeTheLastOneLeft() {
        presence.entered(first)
        presence.entered(second)
        presence.left(first)
        assertEquals(second, presence.current.value)
        presence.left(second)
        assertNull(presence.current.value)
    }

    @Test
    fun twoPagesOfOneChatCountTogether() {
        presence.entered(first)
        presence.entered(first)
        presence.left(first)
        assertEquals(first, presence.current.value)
        presence.left(first)
        assertNull(presence.current.value)
    }
}
