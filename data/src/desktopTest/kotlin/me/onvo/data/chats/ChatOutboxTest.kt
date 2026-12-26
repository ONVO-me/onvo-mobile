package me.onvo.data.chats

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.async
import me.onvo.core.result.AppResult
import me.onvo.data.chats.ChatServer.Trouble
import me.onvo.domain.chats.ChatChange
import me.onvo.domain.chats.ChatDraft
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatLine
import me.onvo.domain.chats.ChatMessage
import me.onvo.domain.chats.ChatQuote
import me.onvo.domain.chats.ChatTimeline
import me.onvo.domain.chats.MessageAction
import me.onvo.domain.chats.OutboxMessage
import me.onvo.domain.chats.OutboxMessage.Failure
import me.onvo.domain.chats.OutboxMessage.State
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.session.LoginEnding

class ChatOutboxTest {
    private val soon = 100.milliseconds

    @Test
    fun keepsTheOrder() = ChatWorld.test {
        for (text in listOf("a", "b", "c", "d")) app.outbox.enqueue(write(text))
        assertEquals(4, states().size, "All of them show at once")
        pass(soon)
        assertEquals(List<State>(4) { State.Sent }, states())
        assertEquals(listOf("a", "b", "c", "d"), server.bodies)
    }

    @Test
    fun waitsForTheNetworkAndForTheServer() = ChatWorld.test {
        server.trouble(Trouble.Offline, Trouble.Status(429))
        app.outbox.enqueue(write("a"))
        pass(soon)
        assertEquals(listOf<State>(State.Waiting), states())
        live.isConnected.value = true
        pass(soon)
        assertEquals(2, server.count("POST dms"), "The new connection shortens the pause")
        assertEquals(listOf<State>(State.Sending), states(), "Too many requests is not a missing connection")
        app.outbox.resume()
        pass(soon)
        assertEquals(2, server.count("POST dms"), "A connection can not shorten what the server asked for")
        pass(11.seconds)
        assertEquals(listOf<State>(State.Sent), states())
    }

    @Test
    fun aPauseHoldsBackNoOtherChat() = ChatWorld.test {
        server.trouble(Trouble.Offline)
        app.outbox.enqueue(write("a"))
        pass(soon)
        app.outbox.enqueue(write("b"))
        app.outbox.enqueue(write("c", group))
        pass(soon)
        assertEquals(listOf("c"), server.bodies, "But the second message of the same chat waits behind the first")
        pass(3.seconds)
        assertEquals(listOf("c", "a", "b"), server.bodies)
    }

    @Test
    fun aLostAnswerSendsNothingTwice() = ChatWorld.test {
        server.trouble(Trouble.LostAnswer)
        app.outbox.enqueue(write("once"))
        pass(5.seconds)
        assertEquals(listOf<State>(State.Sent), states())
        assertEquals(2, server.count("POST dms"))
        assertEquals(listOf("once"), server.bodies)
    }

    @Test
    fun survivesTheEndOfTheProcess() = ChatWorld.test {
        server.isOffline = true
        app.outbox.enqueue(write("later"))
        app.outbox.setDraft(direct, ChatDraft("half a thou", reply = ChatQuote("4", "2", "Maya", "Hi", null)))
        pass(soon)
        server.isOffline = false
        restart()
        pass(soon)
        val draft = app.outbox.state.value.drafts[direct]
        assertEquals("half a thou", draft?.text)
        assertEquals("4", draft?.reply?.id)
        assertEquals(listOf<State>(State.Sent), states())
        assertEquals(listOf("later"), server.bodies)
    }

    @Test
    fun accountsStayApart() = ChatWorld.test {
        app.outbox.setDraft(direct, ChatDraft("secret"))
        server.isOffline = true
        app.outbox.enqueue(write("mine"))
        pass(soon)
        server.isOffline = false
        signIn("5")
        assertTrue(
            app.outbox.state.value.drafts
                .isEmpty(),
        )
        assertTrue(
            app.outbox.state.value.entries
                .isEmpty(),
        )
        pass(60.seconds)
        assertEquals(emptyList(), server.bodies, "Nothing goes out in the name of the next account")
        signIn("1")
        pass(60.seconds)
        assertTrue(
            app.outbox.state.value.drafts
                .isEmpty(),
            "Deleted when somebody else signed in",
        )
        assertEquals(emptyList(), server.bodies)
    }

    /** The token is the first thing that changes. The session follows a moment later. */
    @Test
    fun aNewTokenAloneStopsTheOldOutbox() = ChatWorld.test {
        server.trouble(Trouble.Offline)
        app.outbox.enqueue(write("mine"))
        pass(soon)
        server.http.signIn("5")
        pass(60.seconds)
        assertEquals(emptyList(), server.bodies)
    }

    @Test
    fun signingOutDeletesEverything() = ChatWorld.test {
        app.outbox.setDraft(direct, ChatDraft("secret"))
        pass(soon)
        restart()
        assertEquals(
            "secret",
            app.outbox.state.value.drafts[direct]
                ?.text,
        )
        signOut()
        pass(soon)
        signIn()
        pass(soon)
        assertTrue(
            app.outbox.state.value.drafts
                .isEmpty(),
        )
    }

    @Test
    fun aLoginThatTheServerEndedLeavesTheWork() = ChatWorld.test {
        app.outbox.setDraft(direct, ChatDraft("half"))
        pass(soon)
        signOut(LoginEnding.Expired)
        assertTrue(
            app.outbox.state.value.drafts
                .isEmpty(),
        )
        signIn()
        pass(soon)
        assertEquals(
            "half",
            app.outbox.state.value.drafts[direct]
                ?.text,
        )
    }

    @Test
    fun refusals() = ChatWorld.test {
        server.trouble(Trouble.Status(403), Trouble.Status(422))
        app.outbox.enqueue(write("a"))
        app.outbox.enqueue(write("b"))
        pass(soon)
        assertEquals(listOf<State>(State.Failed(Failure.NotAllowed), State.Failed(Failure.Rejected)), states())
        assertTrue(
            app.outbox.state.value
                .hasFailure(direct),
        )
        val (first, second) = app.outbox.state.value.entries
        app.outbox.retry(first.id)
        app.outbox.discard(second.id)
        pass(soon)
        assertEquals(listOf<State>(State.Sent), states())
        assertEquals(listOf("a"), server.bodies)
    }

    @Test
    fun givesUpAfterADay() = ChatWorld.test {
        app.outbox.enqueue(OutboxMessage.to(direct, "old", createdAt = now - 25.hours))
        pass(soon)
        assertEquals(listOf<State>(State.Failed(Failure.Other)), states())
        assertEquals(0, server.count("POST"))
        app.outbox.retry(
            app.outbox.state.value.entries[0]
                .id,
        )
        pass(soon)
        assertEquals(listOf<State>(State.Sent), states())
    }

    @Test
    fun aRoomThatClosedAfterTheMessageArrived() = ChatWorld.test {
        server.trouble(Trouble.LostAnswer, Trouble.Status(409))
        app.outbox.enqueue(OutboxMessage.to(direct, "Join", GameRef("moss", GameShareKind.Room, room = "r1"), createdAt = now))
        pass(5.seconds)
        assertEquals(listOf<State>(State.Sent), states())
    }

    @Test
    fun aQuoteThatIsGoneBecomesANewMessage() = ChatWorld.test {
        server.trouble(Trouble.Status(404))
        app.outbox.enqueue(OutboxMessage.to(direct, "Yes", reply = ChatQuote("4", "2", null, "Hi", null), createdAt = now))
        pass(soon)
        assertEquals(listOf<State>(State.Failed(Failure.ReplyGone)), states())
        val old = app.outbox.state.value.entries[0]
        app.outbox.retry(old.id)
        assertNull(
            app.outbox.state.value.entries[0]
                .message.reply,
        )
        assertTrue(
            app.outbox.state.value.entries[0]
                .id != old.id,
            "Another content needs another ID",
        )
        pass(soon)
        assertEquals(listOf<State>(State.Sent), states())
    }

    @Test
    fun aMessageThatWentNowhereLooksSent() = ChatWorld.test {
        server.isSilent = true
        app.outbox.enqueue(write("hey"))
        pass(soon)
        assertEquals(listOf<State>(State.Sent), states())
        val outbox = app.outbox as ChatOutboxImpl
        outbox.settle(direct, listOf(ChatMessage("99", "2", now, "newer")))
        outbox.change(
            outbox.state.value.entries[0]
                .id,
            ChatChange.React("🔥"),
        )
        pass(soon)
        restart()
        val entry =
            app.outbox.state.value
                .entries(direct)
                .single()
        val line = ChatTimeline.lines(emptyList(), direct, "1", listOf(entry)).single()
        assertEquals(ChatLine.Delivery.Sent, line.delivery)
        assertEquals("🔥", line.message.myReaction)
        assertEquals(
            listOf(MessageAction.Reply, MessageAction.Copy, MessageAction.Edit, MessageAction.Unsend),
            MessageAction.menu(line, isOpen = true, isGroup = false, canPlay = false),
        )
    }

    @Test
    fun aShareGivesUpAndRepeatsWithTheSameId() = ChatWorld.test {
        server.trouble(Trouble.LostAnswer, *Array(20) { Trouble.Offline })
        val outbox = app.outbox
        val first = app.scope.async { outbox.deliver(write("Look")) }
        pass(21.seconds)
        assertIs<AppResult.Failure<*>>(first.await())
        while (server.bodies.size < 2 && server.count("POST") < 40) {
            val again = app.scope.async { outbox.deliver(write("Look")) }
            pass(21.seconds)
            if (again.await() is AppResult.Success) break
        }
        assertEquals(listOf("Look"), server.bodies)
        val next = app.scope.async { outbox.deliver(write("Look")) }
        pass(1.seconds)
        assertIs<AppResult.Success<*>>(next.await())
        assertEquals(listOf("Look", "Look"), server.bodies, "After a success it is a new message")
    }

    @Test
    fun nothingGoesOutAfterTheLoginEnded() = ChatWorld.test {
        server.trouble(Trouble.Offline)
        val outbox = app.outbox
        outbox.enqueue(write("late"))
        pass(soon)
        signOut()
        outbox.resume()
        outbox.enqueue(write("later"))
        pass(60.seconds)
        assertEquals(emptyList(), server.bodies)
    }

    @Test
    fun leavingAChatTakesItsMessagesAlong() = ChatWorld.test {
        server.isOffline = true
        app.outbox.enqueue(write("a"))
        app.outbox.enqueue(write("b", group))
        pass(soon)
        app.outbox.clear(ChatID.Direct("2"))
        server.isOffline = false
        pass(60.seconds)
        assertEquals(listOf("b"), server.bodies)
        assertEquals(
            1,
            app.outbox.state.value.entries
                .toImmutableList()
                .size,
        )
    }
}
