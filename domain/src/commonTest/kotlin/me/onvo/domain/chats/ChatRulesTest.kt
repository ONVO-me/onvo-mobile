package me.onvo.domain.chats

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import kotlinx.datetime.TimeZone
import me.onvo.core.error.AppError
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind

/** The first cases are the ones that the web and the iOS app share (`chat-rules/vectors.json`). */
class ChatRulesTest {
    private class Run(
        val sender: String,
        val at: String,
        /** As the web shows it in English. */
        val heading: String,
        val continued: Boolean,
        val removed: Boolean = false,
        val reply: Boolean = false,
        val story: Boolean = false,
    )

    private val runs =
        listOf(
            Run("1", "2025-12-31T23:59:00Z", "Dec 31, 2025", continued = false),
            Run("1", "2026-12-20T08:00:00Z", "Sun, Dec 20", continued = false),
            Run("1", "2026-12-23T23:58:00Z", "Yesterday", continued = false),
            Run("1", "2026-12-24T00:01:00Z", "Today", continued = false),
            Run("1", "2026-12-24T00:05:59Z", "", continued = true),
            Run("1", "2026-12-24T00:10:59Z", "", continued = false),
            Run("2", "2026-12-24T00:11:00Z", "", continued = false),
            Run("2", "2026-12-24T00:11:30Z", "", continued = false, reply = true),
            Run("2", "2026-12-24T00:12:00Z", "", continued = true),
            Run("2", "2026-12-24T00:12:10Z", "", continued = false, removed = true),
            Run("2", "2026-12-24T00:12:20Z", "", continued = false),
            Run("2", "2026-12-24T00:12:30Z", "", continued = false, story = true),
        )

    @Test
    fun runsAndHeadings() {
        val quote = ChatQuote(id = "1", senderId = "1", author = null, body = "a", title = null)
        val messages =
            runs.mapIndexed { index, run ->
                message(
                    "$index",
                    run.sender,
                    at = Instant.parse(run.at),
                    reply = quote.takeIf { run.reply },
                    story = run.story,
                    removed = run.removed,
                )
            }
        val lines = ChatTimeline.lines(messages, ChatID.Group("7"), viewer = "9", now = noon, zone = TimeZone.UTC)
        runs.forEachIndexed { index, run ->
            val line = lines[index]
            assertEquals(run.continued, !line.startsRun, "Line $index")
            val heading =
                when (line.heading) {
                    null -> ""
                    ChatLine.Heading.Today -> "Today"
                    ChatLine.Heading.Yesterday -> "Yesterday"
                    is ChatLine.Heading.Weekday -> "Sun, Dec 20"
                    is ChatLine.Heading.Date -> "Dec 31, 2025"
                }
            assertEquals(run.heading, heading, "Line $index")
        }
    }

    @Test
    fun addresses() {
        val cases =
            listOf(
                "https://onvo.me/maya/msg/12" to true,
                "https://onvo.me/maya?story=3" to true,
                "https://onvo.me/maya#message" to true,
                "https://onvo.me/games/link_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa" to true,
                "https://onvo.me/maya" to false,
                "https://onvo.me/settings" to false,
                "look https://onvo.me/maya/msg/12" to false,
                "https://example.com/maya/msg/12" to false,
            )
        for ((text, isLink) in cases) assertEquals(isLink, ChatText.isAddress(text), text)
    }

    @Test
    fun mentions() {
        val people = listOf("maya", "leo", "maya_123").map { ChatMention(it, it) }
        val cases =
            listOf(
                "hi @maya" to listOf("@maya"),
                "@maya, @LEO!" to listOf("@maya", "@LEO"),
                "mail@maya.com" to emptyList(),
                "@@maya" to emptyList(),
                "@a" to emptyList(),
                "مرحبا @maya" to listOf("@maya"),
                "مرحبا@maya" to emptyList(),
                "@maya_123." to listOf("@maya_123"),
                "😂 @leo 😂" to listOf("@leo"),
            )
        for ((text, found) in cases) {
            val mentions = ChatText.mentions(text, people, people.map { it.id }.toSet())
            assertEquals(found, mentions.map { text.substring(it.range) }, text)
        }
        assertEquals(emptyList(), ChatText.mentions("hi @maya", people, setOf("leo")), "Left the group")
    }

    @Test
    fun typingAName() {
        val cases =
            listOf(
                "@" to "",
                "hi @" to "",
                "hi @ma" to "ma",
                "hi@ma" to null,
                "hi @ma " to null,
                "(@ma" to "ma",
                "م@ma" to null,
                "😂@Le" to "le",
            )
        for ((text, query) in cases) assertEquals(query, ChatText.mentionQuery(text), text)
        assertEquals("hi @maya ", ChatText.completing("hi @ma", "maya"))
        assertEquals("hi @", ChatText.startingMention("hi"))
        assertEquals("hi @", ChatText.startingMention("hi "))
        assertEquals("hi @", ChatText.startingMention("hi @"))
    }

    @Test
    fun onlyEmoji() {
        assertTrue(ChatText.isOnlyEmoji("❤️👍🏽👨‍👩‍👧"))
        assertTrue(ChatText.isOnlyEmoji("🇪🇬"))
        for (text in listOf("", "1", "#", "a👍", "👍👍👍👍", "👍 👍")) assertFalse(ChatText.isOnlyEmoji(text), text)
    }

    @Test
    fun content() {
        val pasted = ChatContent.of(message("1", body = "Try it\nhttps://onvo.me/games/mosslight"))
        assertEquals("Try it", pasted.text)
        assertEquals("mosslight", pasted.card?.id)
        assertNull(ChatContent.of(message("1", body = "  ")).text)
    }

    @Test
    fun marks() {
        val direct = ChatID.Direct("2")
        val messages = listOf(message("1", "1", at = at(1)), message("2", "1", at = at(2)))

        fun marks(
            chat: ChatID,
            viewer: String?,
            vararg all: ChatMessage,
        ) = ChatTimeline.lines(all.toList(), chat, viewer).map { it.delivery }
        assertEquals(listOf(null, ChatLine.Delivery.Sent), marks(direct, null, *messages.toTypedArray()), "Known without an account")
        assertEquals(listOf<ChatLine.Delivery?>(null, null), marks(ChatID.Group("7"), "1", *messages.toTypedArray()))
        assertEquals(listOf<ChatLine.Delivery?>(null), marks(direct, "1", message("1", "1", removed = true)))
        assertEquals(listOf<ChatLine.Delivery?>(ChatLine.Delivery.Read), marks(direct, "1", message("1", "1", seen = true)))
    }

    @Test
    fun menus() {
        fun menu(
            message: ChatMessage,
            isOpen: Boolean = true,
            isGroup: Boolean = false,
            canPlay: Boolean = false,
            delivery: ChatLine.Delivery? = null,
        ): List<MessageAction> {
            val chat = if (isGroup) ChatID.Group("7") else ChatID.Direct("2")
            val line = ChatTimeline.lines(listOf(message), chat, viewer = "1").first().copy(delivery = delivery)
            return MessageAction.menu(line, isOpen, isGroup, canPlay)
        }
        run {
            val own = message("1", "1")
            assertEquals(listOf(MessageAction.Reply, MessageAction.Copy, MessageAction.Edit, MessageAction.Unsend), menu(own))
            assertEquals(listOf(MessageAction.Copy, MessageAction.Unsend), menu(own, isOpen = false))
            assertEquals(
                listOf(MessageAction.Reply, MessageAction.CreateRoom, MessageAction.Copy, MessageAction.Report),
                menu(message("1"), isGroup = true, canPlay = true),
            )
            assertEquals(listOf(MessageAction.Copy), menu(message("1"), isOpen = false))
            assertEquals(emptyList(), menu(message("1", removed = true)))
            assertEquals(
                listOf(MessageAction.Retry, MessageAction.Copy, MessageAction.Edit, MessageAction.Discard),
                menu(own, delivery = ChatLine.Delivery.Waiting),
            )
            assertEquals(listOf(MessageAction.Copy), menu(own, delivery = ChatLine.Delivery.Sending))
        }
    }

    @Test
    fun locks() {
        fun lock(
            restriction: ChatRestriction?,
            unavailable: Boolean = false,
            isBlocked: Boolean = false,
            isGone: Boolean = false,
        ) = ChatLock.of(DirectChatState(muted = false, restriction, unavailable), isBlocked, isGone)
        assertNull(lock(null))
        assertEquals(ChatLock.Blocked, lock(ChatRestriction.Blocking))
        assertEquals(ChatLock.Blocked, lock(null, isBlocked = true))
        assertEquals(ChatLock.MustFollow, lock(ChatRestriction.Followers))
        assertEquals(ChatLock.MustBeFollowed, lock(ChatRestriction.Following))
        for (other in listOf(ChatRestriction.Paused, ChatRestriction.Verified, ChatRestriction.Country, ChatRestriction.Other)) {
            assertEquals(ChatLock.Closed, lock(other))
        }
        assertEquals(ChatLock.Closed, lock(null, unavailable = true))
        assertEquals(ChatLock.Closed, lock(null, isGone = true))
        val alone = ChatGroup("7", "Crew", muted = false, ownerId = "1", members = persistentListOf(person("1")))
        assertEquals(ChatLock.Alone(canAdd = true), ChatLock.of(alone, "1"))
        assertEquals(ChatLock.Alone(canAdd = false), ChatLock.of(alone, "3"))
    }

    @Test
    fun rolesAndRoom() {
        val group = ChatGroup("7", "Crew", muted = false, ownerId = "1", members = persistentListOf(person("1"), person("2")))
        assertEquals(listOf(GroupRole.Owner, GroupRole.Member, null, null), listOf("1", "2", "3", null).map(group::role))
        assertEquals(listOf(false, true, true, false), listOf(1, 2, 31, 32).map(GroupRoom.New::fits))
        assertEquals(listOf(false, true, true, false), listOf(0, 1, 2, 3).map(GroupRoom.adding(30)::fits))
        assertFalse(GroupRoom.adding(32).fits(1))
    }

    @Test
    fun reactions() {
        val hearts = message("1").reacting("❤️")
        assertEquals(listOf(ChatReaction("❤️", 1, true)), hearts.reactions)
        assertEquals(listOf(ChatReaction("🔥", 1, true)), hearts.reacting("🔥").reactions, "One for each person")
        assertEquals(emptyList(), hearts.reacting("❤️").reactions, "The same again takes it away")
        val shared = message("1").copy(reactions = persistentListOf(ChatReaction("🔥", 2, false)))
        assertEquals(
            3,
            shared
                .reacting("🔥")
                .reactions
                .first()
                .count,
        )
        assertEquals(shared, shared.reacting("🔥").reacting(null))
    }

    /** What happens after a failed attempt. */
    @Test
    fun theNextAttempt() {
        val room = GameRef("moss", GameShareKind.Room, room = "r1")

        fun next(
            error: AppError,
            game: GameRef? = null,
            reply: ChatQuote? = null,
            attempts: Int = 1,
        ) = OutboxMessage.to(ChatID.Direct("2"), "a", game, reply).copy(attempts = attempts).next(error)

        fun refused(status: Int) = AppError.Network.ClientError(status)
        val offline = AppError.Network.NoConnection()
        assertEquals(
            listOf(2, 4, 8, 16, 30, 30),
            (1..6).map {
                (next(offline, attempts = it) as OutboxMessage.Next.Retry).after.inWholeSeconds.toInt()
            },
        )
        assertEquals(OutboxMessage.Next.Retry(10.seconds), next(AppError.Network.RateLimited()))
        assertEquals(OutboxMessage.Next.Retry(30.seconds), next(AppError.Auth.SessionExpired()))
        assertEquals(OutboxMessage.Next.Fail(OutboxMessage.Failure.NotAllowed), next(refused(403)))
        assertEquals(OutboxMessage.Next.Fail(OutboxMessage.Failure.Rejected), next(refused(422)))
        val quote = ChatQuote("1", "2", null, "a", null)
        assertEquals(OutboxMessage.Next.Fail(OutboxMessage.Failure.ReplyGone), next(refused(404), reply = quote))
        assertEquals(OutboxMessage.Next.Fail(OutboxMessage.Failure.RoomClosed), next(refused(404), room, quote))
        assertEquals(
            OutboxMessage.Next.Fail(OutboxMessage.Failure.RoomClosed),
            next(AppError.Network.Conflict(), room),
        )
        assertEquals(OutboxMessage.Next.Fail(OutboxMessage.Failure.Other), next(AppError.Network.Conflict()))
    }
}
