package me.onvo.feature.player.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import me.onvo.feature.player.Treehouse
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.RoomAudience
import me.onvo.play.contract.RoomChatMessage
import me.onvo.play.contract.RoomChatTarget
import me.onvo.play.contract.RoomChatTarget.Direct
import me.onvo.play.contract.RoomChatTarget.Group
import me.onvo.play.contract.RoomChatTarget.Room
import me.onvo.play.contract.RoomGroup
import me.onvo.play.contract.RoomMember
import me.onvo.play.contract.RoomPerson
import me.onvo.play.contract.RoomSnapshot

class RoomChatModelTest {
    private var clock = 1_800_000_000_000
    private val sent = mutableListOf<Pair<String, RoomChatTarget>>()
    private val waits = mutableListOf<Duration>()
    private var refusal: PlayError? = null

    /** Runs in place of the network, before the answer. */
    private var whileSending: () -> Unit = {}

    private fun makeChat(room: RoomSnapshot? = Treehouse.snapshot()) = RoomChatModel(
        deliver = { text, target ->
            sent += text to target
            whileSending()
            refusal?.let { throw it }
        },
        now = { clock },
        wait = { waits += it },
    ).apply { update(room) }

    private val RoomChatModel.now get() = state.value

    private fun message(
        text: String,
        from: String = "ben",
        to: RoomChatTarget = Room,
        id: String = "$from-$text",
    ) = RoomChatMessage(id, from, text, to)

    private fun RoomChatModel.hear(
        text: String,
        to: RoomChatTarget = Room,
        from: String = "ben",
    ) = receive(message(text, from, to), isMine = false, senderName = "Ben")

    private fun RoomChatModel.texts(target: RoomChatTarget) = now.messages(target).map { it.message.text }

    @Test
    fun `an own message appears at once and only once`() = runTest {
        val chat = makeChat()
        whileSending = {
            assertEquals(listOf(true), chat.now.entries.map { it.isPending })
            chat.receive(message("Hi", from = "ana", id = "42"), isMine = true, senderName = "Ana")
        }
        chat.send("  Hi \n")
        assertEquals(listOf("Hi" to Room as RoomChatTarget), sent)
        assertEquals(listOf("42"), chat.now.entries.map { it.message.id })
        assertEquals(listOf(false), chat.now.entries.map { it.isPending })
        assertEquals(listOf("local-1"), chat.now.entries.map { it.id }, "the row must not be replaced on screen")
    }

    @Test
    fun `the room's copy may come after the receipt`() = runTest {
        val chat = makeChat()
        chat.send("Hi")
        assertEquals(listOf(false), chat.now.entries.map { it.isPending })
        chat.receive(message("Hi", from = "ana", id = "42"), isMine = true, senderName = "Ana")
        assertEquals(listOf("42"), chat.now.entries.map { it.message.id })
    }

    @Test
    fun `a refused message disappears and the reason is thrown`() = runTest {
        val chat = makeChat()
        refusal = PlayError("chat_disabled")
        assertEquals("chat_disabled", assertFailsWith<PlayError> { chat.send("Hi") }.code)
        assertTrue(chat.now.entries.isEmpty())
    }

    @Test
    fun `two quick messages are spaced instead of refused`() = runTest {
        val chat = makeChat()
        chat.send("One")
        clock += 200
        chat.send("Two")
        assertEquals(listOf("One", "Two"), sent.map { it.first })
        assertEquals(listOf(300.milliseconds), waits)
    }

    @Test
    fun `a message does not follow the player into another room`() = runTest {
        lateinit var chat: RoomChatModel
        chat =
            RoomChatModel({ text, target -> sent += text to target }, { clock }, { chat.update(Treehouse.snapshot(id = "elsewhere")) })
        chat.update(Treehouse.snapshot())
        chat.send("first")
        assertEquals(PlayError.sessionChanged.code, assertFailsWith<PlayError> { chat.send("late") }.code)
        assertEquals(listOf("first"), sent.map { it.first })
    }

    @Test
    fun `a quick reply never lands in a private conversation`() = runTest {
        val chat = makeChat()
        chat.setTarget(Direct("ben"))
        chat.setDraft("between us")
        chat.send("Nice one!", requireNotNull(chat.now.quickTarget))
        assertEquals<List<Any>>(listOf("Nice one!" to Room), sent)
        assertEquals("between us", chat.now.draft)
        assertEquals(Direct("ben"), chat.now.target)
        chat.update(Treehouse.snapshot(audience = RoomAudience(roomChat = false)))
        assertNull(chat.now.quickTarget)
    }

    @Test
    fun `conversations follow what the room allows`() {
        val people = Treehouse.people + RoomMember("watcher", spectator = true) + RoomMember("gone", connected = false)
        val audience = RoomAudience(group = RoomGroup("red", "Red"), groupChat = true)
        val chat = makeChat(Treehouse.snapshot(audience = audience, members = people))
        assertEquals(listOf(Room, Group, Direct("ben"), Direct("cleo")), chat.now.conversations.toList())
    }

    @Test
    fun `private messages stay in their conversation and off the screen`() {
        val chat = makeChat()
        chat.hear("psst", Direct("ana"))
        chat.receive(message("sure", "ana", Direct("ben")), isMine = true, senderName = "Ana")
        assertEquals(listOf("psst", "sure"), chat.texts(Direct("ben")))
        assertEquals<Set<RoomChatTarget>>(setOf(Direct("ben")), chat.now.unreadTargets)
        assertTrue(chat.now.floating.isEmpty())
        assertTrue(chat.texts(Room).isEmpty())
    }

    @Test
    fun `only the open conversation counts as read`() {
        val chat = makeChat()
        chat.hear("a")
        chat.hear("b", Direct("ana"))
        assertEquals(2, chat.now.unread)
        chat.isVisible = true
        assertEquals<Set<RoomChatTarget>>(setOf(Direct("ben")), chat.now.unreadTargets)
        chat.setTarget(Direct("ben"))
        assertEquals(0, chat.now.unread)
        chat.hear("c", Direct("ana"))
        assertEquals(0, chat.now.unread)
    }

    @Test
    fun `floating lines keep the newest three`() {
        val chat = makeChat()
        for (text in listOf("1", "2", "3", "4")) chat.hear(text)
        assertEquals(listOf("2", "3", "4"), chat.now.floating.map { it.message.text })
        chat.dismissFloating(chat.now.floating[0].id)
        assertEquals(listOf("3", "4"), chat.now.floating.map { it.message.text })
        chat.isVisible = true
        assertTrue(chat.now.floating.isEmpty())
    }

    @Test
    fun `a group change erases everything`() {
        fun room(scope: String) =
            Treehouse.snapshot(audience = RoomAudience(group = RoomGroup("red", "Red"), scope = scope, groupChat = true))
        val chat = makeChat(room("s1"))
        chat.hear("secret", Group)
        chat.setTarget(Group)
        chat.update(room("s2"))
        assertTrue(chat.now.entries.isEmpty())
        assertEquals(0, chat.now.unread)
        assertEquals(Room, chat.now.target)
    }

    @Test
    fun `losing a conversation moves to the first one`() {
        val chat = makeChat()
        chat.setTarget(Direct("cleo"))
        chat.hear("hey")
        chat.update(Treehouse.snapshot(members = Treehouse.people.dropLast(1)))
        assertEquals(Room, chat.now.target)
        assertEquals(1, chat.now.entries.size, "the room's own messages stay")
    }

    @Test
    fun `hiding a player`() {
        val chat = makeChat()
        chat.hear("spam")
        chat.setHidden("ben", true)
        chat.hear("more spam")
        assertTrue(chat.texts(Room).isEmpty())
        assertTrue(chat.now.floating.isEmpty())
        chat.setHidden("ben", false)
        assertEquals(2, chat.texts(Room).size)
    }

    /** The account behind a seat is known only after a while, so its first words are already here. */
    @Test
    fun `a blocked account is neither read nor written to`() {
        val chat = makeChat()
        assertTrue(Direct("ben") in chat.now.conversations)
        chat.hear("early")
        chat.hear("private", to = Direct("ana"))
        chat.setTarget(Direct("ben"))
        chat.setBlocked(setOf("ben"), Treehouse.snapshot())
        chat.hear("late")
        assertTrue(chat.texts(Room).isEmpty())
        assertTrue(chat.now.floating.isEmpty())
        assertEquals(0, chat.now.unread)
        assertTrue(Direct("ben") !in chat.now.conversations)
        assertEquals(Room, chat.now.target)
        chat.setHidden("ben", false)
        assertTrue(chat.texts(Room).isEmpty(), "Only unblocking brings them back")
        chat.setBlocked(emptySet(), Treehouse.snapshot())
        assertEquals(2, chat.texts(Room).size)
    }

    @Test
    fun `the field explains why it is closed`() {
        val muted = listOf(Treehouse.people[0].copy(textMuted = true)) + Treehouse.people.drop(1)
        val silent = RoomAudience(canChat = false)

        fun availability(room: RoomSnapshot?) = makeChat(room).now.availability
        assertEquals(ChatAvailability.Ready, availability(Treehouse.snapshot()))
        assertEquals(ChatAvailability.Off, availability(null))
        assertEquals(ChatAvailability.Muted, availability(Treehouse.snapshot(audience = silent, members = muted)))
        assertEquals(ChatAvailability.Reconnecting, availability(Treehouse.snapshot(status = RoomSnapshot.Status.Reconnecting)))
        assertEquals(ChatAvailability.ReadOnly, availability(Treehouse.snapshot(audience = silent)))
        assertEquals(ChatAvailability.Off, availability(Treehouse.snapshot(audience = RoomAudience(roomChat = false, direct = false))))
    }

    @Test
    fun `the log keeps a hundred messages`() {
        val chat = makeChat()
        repeat(130) { chat.hear("m$it") }
        assertEquals(100, chat.now.entries.size)
        assertEquals(
            "m30",
            chat.now.entries
                .first()
                .message.text,
        )
    }

    @Test
    fun `runs follow person, day and pause`() {
        val chat = makeChat()
        clock = Instant.parse("2026-12-24T23:49:50Z").toEpochMilliseconds()

        fun say(
            text: String,
            from: String,
            after: Int,
        ) {
            clock += after * 1000
            chat.hear(text, from = from)
        }

        fun rows() = ChatRuns.rows(chat.now.messages(Room), clock, zone = "UTC")
        say("a", "ben", 0)
        say("b", "ben", 299)
        say("c", "ben", 300)
        say("d", "cleo", 1)
        say("e", "cleo", 5)
        assertEquals(listOf(true, false, true, true, false), rows().map { it.startsRun })
        assertEquals(listOf(false, true, true, false, true), rows().map { it.endsRun })
        assertTrue(rows().all { it.day == null }, "the first day needs no heading")
        say("f", "cleo", 10)
        assertEquals(ChatRow.Day.Today, rows().last().day)
        assertTrue(rows().last().startsRun, "midnight starts a new run")
    }

    @Test
    fun `unsent words never reach other readers`() {
        val chat = makeChat()
        chat.setTarget(Direct("ben"))
        chat.setDraft("between us")
        chat.isVisible = false
        assertEquals("between us", chat.now.draft, "closing the sheet keeps them")
        chat.update(Treehouse.snapshot(members = listOf(Treehouse.people[0], Treehouse.people[2])))
        assertEquals(Room, chat.now.target)
        assertEquals("", chat.now.draft, "Ben left, and the room must not get his message")
        chat.setDraft("for this room")
        chat.update(Treehouse.snapshot(id = "elsewhere"))
        assertEquals("", chat.now.draft)
    }

    @Test
    fun `length is counted like the service`() = runTest {
        val astronaut = "\uD83D\uDC69\u200D\uD83D\uDE80"
        makeChat().send(astronaut.repeat(100))
        assertEquals(astronaut.repeat(60), sent.single().first, "whole characters only")
    }

    @Test
    fun `old lines do not float over the game later`() {
        val chat = makeChat()
        chat.hear("a")
        chat.clearFloating()
        assertTrue(chat.now.floating.isEmpty())
        assertEquals(1, chat.now.entries.size)
        assertEquals(1, chat.now.unread)
    }
}

class RoomMentionsTest {
    private val people = listOf(RoomPerson("1", "maya", "Maya Stone"), RoomPerson("2", "marlon", null), RoomPerson("3", "kai", "Marcus"))

    @Test
    fun `suggestions follow what is typed after the at sign`() {
        fun names(text: String) = RoomMentions.suggestions(text, people, me = "2").map { it.username }
        assertEquals(listOf("maya", "kai"), names("hi @ma"))
        assertEquals(listOf("maya"), names("@may"))
        assertTrue(names("mail@ma").isEmpty())
        assertTrue(names("@maya hi").isEmpty())
        assertEquals("hi @maya ", RoomMentions.insert("hi @ma", people[0]))
    }

    @Test
    fun `only names of the room are mentions`() {
        assertEquals(listOf(3..7), RoomMentions.ranges("hi @maya, @nobody and a@maya", setOf("maya")))
        assertTrue(RoomMentions.mentions("@Maya!", "maya"))
        assertTrue(!RoomMentions.mentions("@mayab", "maya"))
        assertTrue(!RoomMentions.mentions("@maya", null))
        assertTrue(RoomMentions.mentions("yes @maya.", "maya"), "a full stop does not belong to the name")
    }
}
