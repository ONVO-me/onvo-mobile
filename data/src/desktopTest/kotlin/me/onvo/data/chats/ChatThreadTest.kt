package me.onvo.data.chats

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import me.onvo.data.chats.ChatServer.Trouble
import me.onvo.domain.chats.ChatChange
import me.onvo.domain.chats.ChatDraft
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatLine
import me.onvo.domain.chats.ChatLock
import me.onvo.domain.chats.ChatNotice
import me.onvo.domain.chats.ChatThread
import me.onvo.domain.chats.ChatThreadState
import me.onvo.domain.live.AccountTopics
import me.onvo.domain.people.Author
import me.onvo.domain.people.Profile
import me.onvo.domain.people.Relationships

class ChatThreadTest {
    /** Longer than the pause after which the client repeats a dropped request, shorter than the wait for the live connection. */
    private val soon = 600.milliseconds

    private class Screen(
        val thread: ChatThread,
        val looking: Job,
        val notices: MutableList<ChatNotice>,
    ) {
        val state get() = thread.state.value
        val texts get() = state.lines.map { it.message.body }
    }

    /** A screen that shows the chat. */
    private fun ChatWorld.look(chat: ChatID = direct): Screen {
        val thread = app.chats.open(chat, app.scope)
        val notices = mutableListOf<ChatNotice>()
        app.scope.launch { thread.notices.collect { notices += it } }
        val screen = Screen(thread, app.scope.launch { thread.state.collect { } }, notices)
        pass(soon)
        return screen
    }

    private fun ChatWorld.run(work: suspend () -> Unit) {
        app.scope.launch { work() }
        pass(soon)
    }

    private fun ChatWorld.opened(chat: ChatID = direct): Screen = look(chat).also { run(it.thread::load) }

    private fun ChatWorld.news(topic: AccountTopics = AccountTopics.DirectMessages) {
        live.news.tryEmit(topic)
        pass(soon)
    }

    @Test
    fun aMessageIsOneRowFromTheTapToTheAnswer() = ChatWorld.test {
        server.receive("Hi")
        val screen = opened()
        screen.thread.send(ChatDraft("Hello"))
        val sending = screen.state.lines.last()
        assertEquals(ChatLine.Delivery.Sending, sending.delivery)
        pass(soon)
        assertEquals(listOf<String?>("Hi", "Hello"), screen.texts)
        assertEquals(
            ChatLine.Delivery.Sent,
            screen.state.lines
                .last()
                .delivery,
        )
        // The live connection reports the own message too, and the page brings it.
        news()
        news()
        pass(2.seconds)
        assertEquals(listOf<String?>("Hi", "Hello"), screen.texts)
        assertEquals(
            sending.id,
            screen.state.lines
                .last()
                .id,
            "The row keeps its identity",
        )
        assertTrue(
            app.outbox.state.value.entries
                .isEmpty(),
            "The message of the server took over",
        )
    }

    @Test
    fun aLostAnswerIsStillOneBubble() = ChatWorld.test {
        val screen = opened()
        server.trouble(Trouble.LostAnswer)
        screen.thread.send(ChatDraft("once"))
        pass(soon)
        // The message is on the server, and the app does not know.
        news()
        pass(5.seconds)
        assertEquals(listOf<String?>("once"), screen.texts)
        assertEquals(listOf("once"), server.bodies)
    }

    @Test
    fun withoutTheLiveConnectionAnOwnMessageIsStillRead() = ChatWorld.test {
        val screen = opened()
        screen.thread.send(ChatDraft("a"))
        val reads = server.count("GET dms/2")
        pass(2.seconds)
        assertTrue(server.count("GET dms/2") > reads)
        assertTrue(
            app.outbox.state.value.entries
                .isEmpty(),
        )
        assertEquals(1, screen.state.lines.size)
    }

    @Test
    fun newsAreReadOnlyWhileSomebodyLooks() = ChatWorld.test {
        val screen = opened()
        server.receive("one")
        news()
        assertEquals(listOf<String?>("one"), screen.texts)
        screen.looking.cancel()
        pass(soon)
        server.receive("two")
        val reads = server.count("GET dms/2")
        news()
        assertEquals(reads, server.count("GET dms/2"))
        app.scope.launch { screen.thread.state.collect { } }
        pass(soon)
        assertEquals(listOf<String?>("one", "two"), screen.texts, "Coming back reads what was missed")
    }

    @Test
    fun olderPagesHaveNoGapsAndNoDoubles() = ChatWorld.test {
        repeat(100) { server.receive("m$it") }
        val screen = opened()
        assertTrue(screen.state.hasOlder)
        // Something arrives between the pages, which moves nothing.
        server.receive("new")
        news()
        while (screen.state.hasOlder) run(screen.thread::loadOlder)
        assertEquals((0..99).map { "m$it" } + "new", screen.texts)
    }

    @Test
    fun aFailedOlderPageCanBeAskedAgain() = ChatWorld.test {
        repeat(60) { server.receive("m$it") }
        val screen = opened()
        server.isOffline = true
        run(screen.thread::loadOlder)
        assertTrue(screen.state.olderFailed)
        assertFalse(screen.state.isLoadingOlder)
        server.isOffline = false
        val before = screen.state.lines.size
        run(screen.thread::loadOlder)
        assertFalse(screen.state.olderFailed)
        assertTrue(screen.state.lines.size > before)
    }

    @Test
    fun jumpsToAMessageAndFarUp() = ChatWorld.test {
        val ids = (0..499).map { server.receive("m$it") }
        val screen = opened()
        run { screen.thread.show(ids[430]) }
        assertEquals("m430", assertNotNull(screen.state.spot).let { spot -> screen.state.lines.first { it.id == spot.line } }.message.body)
        assertNull(screen.state.island)
        run { screen.thread.show(ids[3]) }
        assertEquals(
            "m3",
            screen.state.island
                ?.message
                ?.body,
            "Alone, with a gap below",
        )
        assertEquals(screen.state.island?.id, screen.state.spot?.line)
        run { screen.thread.show("99999") }
        assertEquals(listOf(ChatNotice.Unavailable), screen.notices)
    }

    @Test
    fun anOldEditIsReadWithoutLosingThePlace() = ChatWorld.test {
        val ids = (0..89).map { server.receive("m$it") }
        val screen = opened()
        run(screen.thread::loadOlder)
        val first =
            screen.state.lines
                .first()
                .id
        server.edit(ids[45], "changed")
        news()
        // Reading again may bring more rows above, never fewer, and none is missing.
        val shown = screen.state.lines.map { it.message.id }
        assertTrue(first in screen.state.lines.map { it.id })
        assertEquals(ids.takeLast(shown.size), shown)
        assertEquals(
            "changed",
            screen.state.lines
                .first { it.message.id == ids[45] }
                .message.body,
        )
    }

    @Test
    fun anOlderPageAfterAnEditElsewhereCatchesUpFirst() = ChatWorld.test {
        val ids = (0..89).map { server.receive("m$it") }
        val screen = opened()
        server.edit(ids[88], "changed")
        run(screen.thread::loadOlder)
        assertTrue(screen.state.lines.size > 30)
        assertEquals(
            "changed",
            screen.state.lines
                .first { it.message.id == ids[88] }
                .message.body,
        )
        assertEquals(
            screen.state.lines.size,
            screen.state.lines
                .map { it.id }
                .toSet()
                .size,
        )
    }

    @Test
    fun receiptsGoOutOnce() = ChatWorld.test {
        val id = server.receive("Hi")
        val screen = opened()
        assertEquals(id, screen.state.unread)
        run { screen.thread.markRead(id) }
        run { screen.thread.markRead(id) }
        assertNull(screen.state.unread)
        news()
        assertNull(screen.state.unread, "The page may still say unread")
        assertEquals(1, server.count("POST dms/2/read"))
        assertTrue("POST dms/2/read $id" in server.requests)
    }

    @Test
    fun aLostReceiptIsTriedAgainAndARefusedOneIsNot() = ChatWorld.test {
        val id = server.receive("Hi")
        val screen = opened()
        // The client repeats once by itself.
        server.trouble(Trouble.Offline, Trouble.Offline)
        run { screen.thread.markRead(id) }
        assertNull(screen.state.unread)
        pass(6.seconds)
        assertEquals(id, screen.state.unread)
        server.trouble(Trouble.Status(403))
        run { screen.thread.markRead(id) }
        pass(60.seconds)
        assertNull(screen.state.unread)
    }

    /** What is on screen may be old, so nothing may be told to the other side. */
    @Test
    fun aSavedCopyMarksNothingAsRead() = ChatWorld.test {
        server.receive("Hi")
        opened()
        server.isOffline = true
        restart()
        val screen = opened()
        assertEquals(listOf<String?>("Hi"), screen.texts, "The last conversation opens without a network")
        assertNull(screen.state.unread)
        assertNotNull(screen.state.error)
        assertEquals(ChatThreadState.Phase.Ready, screen.state.phase)
        server.isOffline = false
        run(screen.thread::refresh)
        assertNull(screen.state.error)
        assertNotNull(screen.state.unread)
    }

    @Test
    fun withNothingSavedAFailureIsAFailure() = ChatWorld.test {
        server.isOffline = true
        val screen = opened()
        assertEquals(ChatThreadState.Phase.Failed, screen.state.phase)
        screen.thread.send(ChatDraft("anyway"))
        pass(soon)
        assertEquals(
            ChatLine.Delivery.Waiting,
            screen.state.lines
                .single()
                .delivery,
        )
    }

    @Test
    fun aRefusedChangeIsTakenBack() = ChatWorld.test {
        val screen = opened()
        screen.thread.send(ChatDraft("mine"))
        pass(soon)
        news()
        server.trouble(Trouble.Status(500))
        val line = screen.state.lines.single()
        val answer = app.scope.async { screen.thread.change(line, ChatChange.Edit("better")) }
        pass(soon)
        assertFalse(answer.await())
        assertEquals(listOf<String?>("mine"), screen.texts)
        assertEquals(listOf(ChatNotice.ActionFailed), screen.notices)
        run { screen.thread.change(line, ChatChange.Edit("better")) }
        assertEquals(listOf<String?>("better"), screen.texts)
        assertEquals(listOf("better"), server.bodies)
    }

    @Test
    fun anEditOfARowThatStillComesFromTheOutbox() = ChatWorld.test {
        val screen = opened()
        screen.thread.send(ChatDraft("mine"))
        pass(soon)
        val line = screen.state.lines.single()
        run { screen.thread.change(line, ChatChange.Edit("better")) }
        pass(3.seconds)
        assertEquals(listOf<String?>("better"), screen.texts)
        assertEquals(listOf("better"), server.bodies)
    }

    @Test
    fun aRefusedMessageBringsTheReason() = ChatWorld.test {
        val screen = opened()
        assertTrue(screen.state.isOpen)
        server.restriction = "followers"
        server.trouble(Trouble.Status(403))
        screen.thread.send(ChatDraft("Hi"))
        pass(soon)
        assertEquals(ChatLock.MustFollow, screen.state.lock)
        assertIs<ChatLine.Delivery.Failed>(
            screen.state.lines
                .single()
                .delivery,
        )
        val draft = screen.thread.discard(screen.state.lines.single())
        assertEquals("Hi", draft?.body)
        assertTrue(screen.state.lines.isEmpty())
    }

    @Test
    fun blockingClearsWhatWaitsOnlyOnceItIsTrue() = ChatWorld.test {
        val screen = opened()
        server.trouble(Trouble.Offline)
        screen.thread.send(ChatDraft("waits"))
        pass(soon)
        follows.relationships.value = Relationships(blocks = persistentMapOf("2" to true))
        pass(soon)
        assertEquals(ChatLock.Blocked, screen.state.lock)
        assertEquals(1, app.outbox.state.value.entries.size, "The block may still fail")
        server.restriction = "blocking"
        run(screen.thread::refresh)
        assertTrue(
            app.outbox.state.value.entries
                .isEmpty(),
        )
    }

    @Test
    fun thePersonComesByItself() = ChatWorld.test {
        people.profile = Profile(Author("2", "maya", displayName = "Maya"))
        val screen = opened()
        assertEquals("Maya", screen.state.name)
        people.profile = Profile(Author("2", "maya"), status = Profile.Status.Deactivated)
        run(screen.thread::load)
        assertEquals(ChatLock.Closed, screen.state.lock)
    }

    // Groups

    @Test
    fun aGroupThatIsLeftElsewhereDisappears() = ChatWorld.test {
        server.receive("Hi")
        run {
            app.chats.groups
                .load()
                .join()
        }
        val screen = opened(group)
        app.outbox.setDraft(group, ChatDraft("half"))
        server.isGone = true
        news(AccountTopics.Groups)
        assertEquals(ChatThreadState.Phase.Gone, screen.state.phase)
        assertTrue(screen.state.lines.isEmpty())
        assertTrue(
            app.chats.groups.items
                .isEmpty(),
        )
        assertTrue(
            app.outbox.state.value.drafts
                .isEmpty(),
        )
        assertNull(app.groups.peek("7"))
    }

    @Test
    fun permissionsFollowTheServer() = ChatWorld.test {
        val screen = opened(group)
        assertTrue(screen.state.isOwner)
        run { app.groups.add("7", listOf("4")) }
        assertEquals(
            listOf("1", "2", "3", "4"),
            screen.state.group
                ?.members
                ?.map { it.id },
        )
        assertTrue("4" in screen.state.present)
        run { app.groups.remove("7", "4") }
        assertEquals(
            3,
            screen.state.group
                ?.members
                ?.size,
        )
        // Somebody else owns it now, and a refusal is how this device learns it.
        server.owner = "2"
        server.trouble(Trouble.Status(403))
        run { app.groups.add("7", listOf("4")) }
        assertFalse(screen.state.isOwner)
        server.members.removeAll { it.first != "1" }
        news(AccountTopics.Groups)
        assertEquals(ChatLock.Alone(canAdd = false), screen.state.lock)
    }

    @Test
    fun aMentionIsKnownBeforeItIsRead() = ChatWorld.test {
        val mention = server.receive("Hey @you", mentions = listOf(mapOf("id" to "1", "username" to "you")))
        repeat(80) { server.receive("m$it") }
        server.mentionId = mention
        val screen = opened(group)
        assertEquals(mention, screen.state.mention)
        run { screen.thread.show(mention) }
        assertNull(screen.state.mention)
        assertEquals(
            "Hey @you",
            screen.state
                .line(mention)
                ?.message
                ?.body,
        )
    }

    @Test
    fun aMuteShowsEverywhereAndIsTakenBack() = ChatWorld.test {
        server.receive("Hi")
        run {
            app.chats.direct
                .load()
                .join()
        }
        val screen = opened()
        run { screen.thread.setMuted(true) }
        assertTrue(screen.state.isMuted)
        assertTrue(
            app.chats.direct.items
                .single()
                .muted,
        )
        server.trouble(Trouble.Offline, Trouble.Offline)
        run { screen.thread.setMuted(false) }
        assertTrue(screen.state.isMuted)
        assertTrue(
            app.chats.direct.items
                .single()
                .muted,
        )
        assertEquals(listOf(ChatNotice.NetworkError), screen.notices)
    }

    @Test
    fun startsAtTheMessageThatWasAskedFor() = ChatWorld.test {
        val ids = (0..99).map { server.receive("m$it") }
        app.chats.openAt(direct, ids[50])
        val screen = opened()
        assertEquals(
            "m50",
            screen.state.lines
                .first { it.id == screen.state.spot?.line }
                .message.body,
        )
    }

    // Lists

    @Test
    fun readingAChatTakesTheDotOffItsRow() = ChatWorld.test {
        val id = server.receive("Hi")
        run {
            app.chats.direct
                .load()
                .join()
        }
        assertEquals(
            1,
            app.chats.direct.items
                .single()
                .unread,
        )
        val screen = opened()
        run { screen.thread.markRead(id) }
        assertEquals(
            0,
            app.chats.direct.items
                .single()
                .unread,
        )
    }

    @Test
    fun markingAsReadIsTakenBackWhenItFails() = ChatWorld.test {
        server.receive("Hi")
        run {
            app.chats.direct
                .load()
                .join()
        }
        server.trouble(Trouble.Status(500))
        run { app.chats.markRead(direct) }
        assertEquals(
            1,
            app.chats.direct.items
                .single()
                .unread,
        )
        run { app.chats.markRead(direct) }
        assertEquals(
            0,
            app.chats.direct.items
                .single()
                .unread,
        )
    }

    @Test
    fun theNextAccountSeesNothingOfTheLast() = ChatWorld.test {
        server.receive("Hi")
        run {
            app.chats.direct
                .load()
                .join()
        }
        val old = app.chats.direct
        opened(group)
        signIn("5")
        assertTrue(
            app.chats.direct.items
                .isEmpty(),
        )
        assertTrue(app.chats.direct !== old)
        assertNull(app.groups.peek("7"))
        server.isOffline = true
        val screen = opened()
        assertTrue(screen.state.lines.isEmpty(), "Also not from the saved copies")
    }

    @Test
    fun leavingAGroup() = ChatWorld.test {
        run {
            app.chats.groups
                .load()
                .join()
        }
        server.trouble(Trouble.Status(500))
        run { app.groups.leave("7") }
        assertEquals(1, app.chats.groups.items.size, "Taken back")
        run { app.groups.leave("7") }
        assertTrue(
            app.chats.groups.items
                .isEmpty(),
        )
        assertTrue("DELETE groups/7/members/1" in server.requests)
    }
}
