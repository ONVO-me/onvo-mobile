package me.onvo.feature.notifications.push

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import me.onvo.domain.chats.ChatID

/** Payloads as `infra/push.ts` and `notifications.service.ts` of the API put them together. */
class PushMessageTest {
    private fun read(
        vararg fields: Pair<String, String>,
        title: String = "",
        body: String = "",
    ) = PushMessage.of(mapOf(*fields, PushMessage.TITLE to title, PushMessage.BODY to body))

    @Test
    fun aDirectMessageNamesThePersonAndTheMessage() {
        val push =
            read(
                "type" to "message",
                "kind" to "dm",
                "target_id" to "812",
                "actor_id" to "7",
                "actor_username" to "maya",
                "recipient_id" to "3",
                title = "Maya Lin new message",
            )
        assertEquals(PushSubject.Chat(ChatID.Direct("7"), "812"), push.subject)
        assertEquals(PushActor("7", "maya", "Maya Lin"), push.actor)
        assertEquals("3", push.recipient)
    }

    @Test
    fun aGroupMessageCarriesTheGroupAndItsName() {
        val push =
            read("type" to "message", "kind" to "group", "group_id" to "44", "target_id" to "900", "actor_id" to "7", body = "Night owls")
        assertEquals(PushSubject.Chat(ChatID.Group("44"), "900", "Night owls"), push.subject)
    }

    @Test
    fun anOlderGroupPushHasTheGroupAsItsTarget() {
        val push = read("type" to "message", "kind" to "group", "target_id" to "44")
        assertEquals(PushSubject.Chat(ChatID.Group("44"), messageId = null), push.subject)
    }

    @Test
    fun aMessageWithoutAKindIsAQuestion() {
        assertEquals(PushSubject.Question("55"), read("type" to "message", "kind" to "", "target_id" to "55").subject)
        assertNull(read("type" to "message", "target_id" to "55", title = "ONVO Guest new message").actor)
    }

    @Test
    fun postsOpenAtTheMessage() {
        val reply = read("type" to "reply", "target_id" to "20", "post_id" to "20", "message_id" to "31")
        assertEquals(PushSubject.Post(PostEvent.Reply, "20", "31"), reply.subject)
        assertEquals(PushSubject.Post(PostEvent.Like, "20", null), read("type" to "like", "target_id" to "20").subject)
        assertEquals(PushSubject.Post(PostEvent.Repost, "20", null), read("type" to "repost", "target_id" to "20").subject)
    }

    @Test
    fun followsAndStories() {
        assertEquals(PushSubject.Follow, read("type" to "follow", "actor_id" to "7").subject)
        assertEquals(PushSubject.Story(StoryEvent.Like, "9"), read("type" to "story_like", "target_id" to "9").subject)
        assertEquals(PushSubject.Story(StoryEvent.View, "9"), read("type" to "story_view", "target_id" to "9").subject)
        assertEquals(PushSubject.Story(StoryEvent.Comment, "9"), read("type" to "story_comment", "target_id" to "9").subject)
    }

    @Test
    fun anOpenRoomNamesTheGame() {
        val room = "0123456789abcdef0123"
        val push =
            read(
                "type" to "system",
                "kind" to "room_ready",
                "game" to "word-storm",
                "room_id" to room,
                title = "Word Storm: the room is open",
            )
        assertEquals(PushSubject.RoomOpen("word-storm", room, "Word Storm"), push.subject)
    }

    @Test
    fun aReplyToAGame() {
        val push = read("type" to "system", "kind" to "game_comment", "game" to "word-storm", "comment_id" to "12")
        assertEquals(PushSubject.GameReply("word-storm", "12"), push.subject)
    }

    @Test
    fun unknownKindsKeepTheWordsOfTheServer() {
        val push = read("type" to "system", "kind" to "build_done", title = "Your game is ready", body = "Open Build")
        assertEquals(PushSubject.Other, push.subject)
        assertEquals("Your game is ready", push.title)
        assertEquals("Open Build", push.body)
        assertEquals(PushSubject.Other, PushMessage.of(emptyMap()).subject)
    }

    @Test
    fun valuesThatCanNotBeIdsCountAsMissing() {
        assertEquals(PushSubject.Other, read("type" to "message", "kind" to "dm", "actor_id" to "../7").subject)
        assertEquals(PushSubject.Question(null), read("type" to "message", "target_id" to "1 or 1").subject)
        assertEquals(PushSubject.Other, read("type" to "like", "target_id" to "0").subject)
        assertEquals(
            PushSubject.Other,
            read(
                "type" to "system",
                "kind" to "room_ready",
                "game" to "a/b",
                "room_id" to "0123456789abcdef0123",
            ).subject,
        )
        assertEquals(
            PushSubject.Other,
            read("type" to "system", "kind" to "room_ready", "game" to "ab", "room_id" to "javascript:x").subject,
        )
        assertNull(read("type" to "follow", "actor_username" to "a b?x=1").actor)
    }

    @Test
    fun aTitleInOtherWordsLeavesTheNameOut() {
        assertEquals(
            PushActor("7", "maya", null),
            read("type" to "like", "target_id" to "2", "actor_id" to "7", "actor_username" to "maya", title = "Hello").actor,
        )
    }
}
