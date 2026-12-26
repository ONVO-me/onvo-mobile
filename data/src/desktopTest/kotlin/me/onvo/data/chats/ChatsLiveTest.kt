package me.onvo.data.chats

import io.ktor.client.HttpClient
import java.util.concurrent.Executors
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import me.onvo.core.dispatcher.AppCoroutineScope
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.data.LiveOnvoApi
import me.onvo.data.api.Api
import me.onvo.data.api.ResponseCache
import me.onvo.data.live.HttpEventStreamTransport
import me.onvo.data.live.LiveUpdatesImpl
import me.onvo.data.posts.EngagementRepositoryImpl
import me.onvo.data.posts.PostNews
import me.onvo.data.posts.PostsRepositoryImpl
import me.onvo.data.questions.QuestionsRepositoryImpl
import me.onvo.domain.chats.ChatChange
import me.onvo.domain.chats.ChatDraft
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatLine
import me.onvo.domain.chats.ChatThread
import me.onvo.domain.chats.ChatThreadState
import me.onvo.domain.people.Author
import me.onvo.domain.questions.AnswerOutcome
import me.onvo.domain.questions.QuestionDraft
import me.onvo.domain.session.SessionState

/**
 * Two people and the real server of the test stack, with its live connection.
 *
 *     gw :data:desktopTest --tests '*ChatsLiveTest' -Ponvo.liveTests=true
 */
class ChatsLiveTest {
    private class Device(
        val user: String,
        val id: String,
        api: Api,
        http: HttpClient,
    ) {
        // Everything of one device runs on one thread, as on the main thread of the app.
        private val thread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val scope = CoroutineScope(SupervisorJob() + thread)
        val live = LiveUpdatesImpl(scope, HttpEventStreamTransport(http), hasLogin = { true })
        private val session = FakeSession().apply { state.value = SessionState.Member(Author(id, user)) }
        private val app = AppCoroutineScope(scope)
        private val news = PostNews()
        val posts = PostsRepositoryImpl(api, app, EngagementRepositoryImpl(api, app, news), news)
        val chats =
            ChatsRepositoryImpl(api, session, { id }, live, FakePeople(), FakeFollows(), folder = null, Dispatchers.IO, scope)
        val groups = GroupsRepositoryImpl(chats)
        val questions = QuestionsRepositoryImpl(api, session, { id }, posts, folder = null, Dispatchers.IO, scope)

        suspend fun <T> on(work: suspend () -> T): T = withContext(thread) { work() }

        suspend fun open(chat: ChatID): ChatThread = on {
            chats.open(chat, scope).also { thread ->
                scope.launch { thread.state.collect { } }
                thread.load()
            }
        }

        fun close() {
            scope.cancel()
            thread.close()
        }
    }

    private suspend fun device(user: String): Device {
        val http = LiveOnvoApi.clientLoggedInAs(user, LiveOnvoApi.DEV_PASSWORD)
        val api = Api(http, ResponseCache(folder = null, io = Dispatchers.IO, account = { null }))
        val id = api.get("users/$user") { it.id("id") }.ok("profile")
        return Device(user, checkNotNull(id), api, http).also { it.on { it.live.start() } }
    }

    private fun live(
        vararg users: String,
        test: suspend (List<Device>) -> Unit,
    ) {
        if (!LiveOnvoApi.enabled) return
        runBlocking {
            val devices = users.map { device(it) }
            try {
                devices.forEach { device -> withTimeoutOrNull(10.seconds) { device.live.isConnected.first { it } } ?: fail("No stream") }
                test(devices)
            } finally {
                devices.forEach { it.close() }
            }
        }
    }

    private fun <T> AppResult<T, AppError>.ok(what: String): T = when (this) {
        is AppResult.Success -> value
        is AppResult.Failure -> fail("$what: $error")
    }

    private suspend fun ChatThread.wait(
        what: String,
        isIt: (ChatThreadState) -> Boolean,
    ): ChatThreadState = withTimeoutOrNull(8.seconds) { state.first(isIt) } ?: fail("Never: $what. Last: ${state.value}")

    @Test
    fun aConversation() = live("eli", "theo") { (eli, theo) ->
        val mine = eli.open(ChatID.Direct(theo.id))
        val theirs = theo.open(ChatID.Direct(eli.id))
        val text = "Test ${Random.nextInt(1_000_000)}"
        assertNull(mine.state.value.lock)

        eli.on { mine.send(ChatDraft(text)) }
        val sent = mine.wait("sent") { state -> state.lines.any { it.message.body == text && it.delivery == ChatLine.Delivery.Sent } }
        val got = theirs.wait("arrived over the live connection") { state -> state.lines.any { it.message.body == text } }
        val line = got.lines.single { it.message.body == text }
        val id = line.message.id
        assertEquals(id, got.unread)

        assertTrue(theo.on { theirs.markRead(id) })
        val read = mine.wait("read") { state -> state.lines.any { it.message.id == id && it.delivery == ChatLine.Delivery.Read } }
        assertEquals(1, read.lines.count { it.message.body == text }, "One row for the own message")
        assertEquals(sent.lines.single { it.message.body == text }.id, read.lines.single { it.message.body == text }.id)

        assertTrue(theo.on { theirs.change(line, ChatChange.React("🔥")) })
        mine.wait("reaction") { state ->
            state
                .line(id)
                ?.message
                ?.reactions
                ?.any { it.emoji == "🔥" } == true
        }

        val own = assertNotNull(mine.state.value.line(id))
        assertTrue(eli.on { mine.change(own, ChatChange.Edit("$text edited")) })
        theirs.wait("edit") { it.line(id)?.message?.body == "$text edited" }

        eli.on { mine.send(ChatDraft("Answer", reply = own.message.quote(null))) }
        theirs.wait("reply") { state ->
            state.lines
                .last()
                .message.reply
                ?.id == id
        }

        for (last in mine.state.value.lines
            .takeLast(2)) {
            val current =
                assertNotNull(
                    mine.wait("settled") { state -> state.line(last.message.id)?.entry == null }.line(last.message.id) ?: last,
                )
            assertTrue(eli.on { mine.change(current, ChatChange.Unsend) })
        }
        theirs.wait("unsent") { it.line(id)?.message?.removed == true }
    }

    @Test
    fun aGroup() = live("eli", "theo", "luna") { (eli, theo, luna) ->
        val id = eli.on { eli.groups.create("Test group", listOf(theo.id, luna.id)) }.ok("create")
        val chat = ChatID.Group(id)
        val owner = eli.open(chat)
        val member = theo.open(chat)
        assertTrue(owner.state.value.isOwner)
        assertEquals(
            3,
            member.state.value.group
                ?.members
                ?.size,
        )

        theo.on { member.send(ChatDraft("Hi @eli")) }
        val named = owner.wait("a mention") { it.mention != null }
        assertEquals("Hi @eli", named.line(named.mention!!)?.message?.body)

        eli.on { eli.groups.remove(id, luna.id) }.ok("remove")
        member.wait("one less") { it.group?.members?.size == 2 }
        val outside = luna.open(chat)
        outside.wait("gone") { it.phase == ChatThreadState.Phase.Gone }
        assertIs<AppResult.Failure<AppError>>(theo.on { theo.groups.add(id, listOf(luna.id)) }, "Only the owner adds people")

        theo.on { theo.groups.leave(id) }.ok("leave")
        owner.wait("alone") { it.lock != null }
        eli.on { eli.groups.leave(id) }.ok("leave last")
    }

    @Test
    fun aQuestion() = live("eli", "theo") { (eli, theo) ->
        val text = "Test question ${Random.nextInt(1_000_000)}?"
        theo.on { theo.questions.ask(QuestionDraft("eli", text)) }.ok("ask")
        eli.on {
            eli.questions.received
                .load()
                .join()
        }
        val question =
            assertNotNull(
                eli.questions.received.items
                    .firstOrNull { it.body == text },
                "In the inbox",
            )
        assertTrue(question.isAnonymous)
        assertNull(question.author, "Nothing names the sender")
        eli.on { eli.questions.markSeen(question.id) }.ok("seen")
        eli.on { eli.questions.setArchived(question.id, true) }.ok("archive")
        eli.on {
            eli.questions.archived
                .load()
                .join()
        }
        assertTrue(
            eli.questions.archived.items
                .any { it.id == question.id },
        )
        eli.on { eli.questions.setArchived(question.id, false) }.ok("unarchive")

        val answer = eli.on { eli.questions.answer(question.id, "Yes") }
        val post = eli.posts.load(assertIs<AnswerOutcome.Published>(answer).postId).ok("post")
        assertEquals(question.id, post.question?.id, "How a lost answer is found again")
        assertNull(eli.questions.peek(question.id))
        assertNull(eli.on { eli.questions.load(question.id) }.ok("load"), "Answered, so it is no longer in the inbox")
        eli.posts.delete(post).ok("delete")
    }
}
