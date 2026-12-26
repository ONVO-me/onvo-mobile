package me.onvo.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PushTargetTest {
    private fun push(vararg data: Pair<String, String>) = PushTarget.of(mapOf(*data))

    @Test
    fun whereItLeads() {
        val expected =
            mapOf(
                push("type" to "reply", "target_id" to "5", "post_id" to "5", "message_id" to "9") to AppLink.Thread("5", "9"),
                push("type" to "follow", "actor_id" to "3", "actor_username" to "lina") to AppLink.Profile("lina"),
                push("type" to "message", "kind" to "dm", "actor_id" to "3", "actor_username" to "") to AppLink.Direct("3"),
                push("type" to "message", "target_id" to "8", "kind" to "") to AppLink.Question("8"),
                push("type" to "story_like", "target_id" to "8") to AppLink.Story("8", panel = AppLink.StoryPanel.Likes),
                push("type" to "system") to AppLink.Notifications,
                push("type" to "something new", "target_id" to "8") to AppLink.Notifications,
                push() to AppLink.Notifications,
                push("type" to "system", "kind" to "game_comment", "game" to "moss", "comment_id" to "5") to
                    AppLink.GameReplies("moss", "5"),
                push("type" to "system", "kind" to "game_comment", "game" to "moss") to AppLink.GameReplies("moss"),
                push("type" to "system", "kind" to "room_ready", "game" to "moss", "room_id" to "0123456789abcdef0123") to
                    AppLink.Room("moss", "0123456789abcdef0123"),
            )
        for ((target, link) in expected) assertEquals(link, target.link)
        assertEquals("12", push("recipient_id" to "12").recipient)
    }

    @Test
    fun theMessageOfAChat() {
        val group = push("type" to "message", "kind" to "group", "target_id" to "90", "group_id" to "7", "actor_id" to "3")
        assertEquals(AppLink.Group("7"), group.link)
        assertEquals(PushTarget.Place.Group("7", "90"), group.place)
        val direct = push("type" to "message", "kind" to "dm", "target_id" to "91", "actor_id" to "3", "actor_username" to "lina")
        assertEquals(AppLink.Direct("lina"), direct.link)
        assertEquals(PushTarget.Place.Direct("3", "91"), direct.place)
        assertNull(push("type" to "message", "kind" to "group", "target_id" to "7").place, "that is the group itself")
        assertNull(push("type" to "message", "target_id" to "8").place)
    }
}
