package me.onvo.feature.notifications.push

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import me.onvo.core.text.Strings
import me.onvo.domain.chats.ChatID

class AlertWriterTest {
    private val writer = AlertWriter("https://onvo.me") { 1_000 }

    private fun write(
        details: PushDetails = PushDetails(),
        vararg fields: Pair<String, String>,
    ): AlertPlan {
        val data = mapOf(*fields)
        return writer.write(PushMessage.of(data), data, details)
    }

    private val direct =
        arrayOf(
            "type" to "message",
            "kind" to "dm",
            "target_id" to "812",
            "actor_id" to "7",
            "actor_username" to "maya",
            PushMessage.TITLE to "Maya Lin new message",
        )

    @AfterTest
    fun english() = Strings.setLanguage("en")

    @Test
    fun aMessageShowsItsTextOnceItIsKnown() {
        val plan = write(PushDetails(name = "Maya", avatarUrl = "/a.webp", text = "Are you in?", time = 5, unread = 2), *direct)
        assertEquals("Maya", plan.title)
        assertEquals("Are you in?", plan.text)
        assertEquals(AlertChannel.Messages, plan.channel)
        val talk = checkNotNull(plan.talk)
        assertEquals(ChatID.Direct("7"), talk.chat)
        assertEquals("812", talk.messageId)
        assertEquals(5, talk.time)
        assertEquals(2, talk.unread)
        assertNull(talk.groupName)
    }

    @Test
    fun withoutANetworkThePushAloneHasToDo() {
        val plan = write(PushDetails(), *direct)
        assertEquals("Maya Lin", plan.title)
        assertEquals("New message", plan.text)
        assertEquals(1_000, plan.talk?.time)
    }

    @Test
    fun aGroupHasItsNameAboveAndThePersonInFront() {
        val plan =
            write(
                PushDetails(name = "Maya", text = "Hi"),
                "type" to "message",
                "kind" to "group",
                "group_id" to "44",
                "target_id" to "9",
                "actor_id" to "7",
                PushMessage.BODY to "Night owls",
            )
        assertEquals("Night owls", plan.title)
        assertEquals("Maya", plan.talk?.person?.name)
        assertEquals("chat:group:44", plan.tag)
    }

    @Test
    fun anAnonymousQuestionNamesNobody() {
        val plan = write(PushDetails(text = "What is your favourite game?"), "type" to "message", "target_id" to "55")
        assertEquals("Somebody asked you a question", plan.title)
        assertNull(plan.face)
        assertEquals("question:55", plan.tag)
        assertEquals(AlertChannel.Questions, plan.channel)
    }

    @Test
    fun aRoomCanBeJoined() {
        val room = "0123456789abcdef0123"
        val plan =
            write(
                PushDetails(),
                "type" to "system",
                "kind" to "room_ready",
                "game" to "word-storm",
                "room_id" to room,
                PushMessage.TITLE to "Word Storm: the room is open",
            )
        assertEquals("Word Storm", plan.title)
        assertTrue(plan.joinUrl.orEmpty().startsWith("https://onvo.me/"))
        assertTrue(plan.joinUrl.orEmpty().contains(room))
    }

    @Test
    fun likesOfOnePostTakeEachOthersPlace() {
        val first = write(PushDetails(), "type" to "like", "target_id" to "20", "actor_id" to "7", "actor_username" to "maya")
        val second = write(PushDetails(), "type" to "like", "target_id" to "20", "actor_id" to "8", "actor_username" to "leo")
        val reply = write(PushDetails(), "type" to "reply", "target_id" to "20", "actor_id" to "8", "actor_username" to "leo")
        assertEquals(first.tag, second.tag)
        assertNotEquals(first.tag, reply.tag)
        assertEquals(AlertChannel.Likes, first.channel)
    }

    @Test
    fun theWordsFollowTheLanguageOfTheApp() {
        Strings.setLanguage("ar")
        assertEquals("رسالة جديدة", write(PushDetails(), *direct).text)
    }

    @Test
    fun theWordsOfThePushDoNotTravelWithTheTap() {
        val payload = write(PushDetails(), *direct).payload
        assertFalse(PushMessage.TITLE in payload)
        assertEquals("812", payload["target_id"])
    }

    @Test
    fun everyKindOfAlertHasANameInBothLanguages() {
        for (language in listOf("en", "ar")) {
            for (channel in AlertChannel.entries) {
                assertNotEquals(channel.nameKey, Strings.text(channel.nameKey, language))
                assertNotEquals(channel.textKey, Strings.text(channel.textKey, language))
            }
        }
    }
}
