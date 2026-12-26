package me.onvo.data.posts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.data.social.Answer
import me.onvo.data.social.FakeServer
import me.onvo.data.social.postJson
import me.onvo.data.social.threadJson
import me.onvo.domain.people.Author
import me.onvo.domain.posts.PendingReply
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostChange
import me.onvo.domain.posts.ReplyDraft
import me.onvo.domain.session.SessionGeneration

class RepliesTest {
    private val now = Instant.parse("2026-12-24T20:00:05Z")
    private val post = Post(id = "1", postId = "10")
    private val me = Author("7", "person7")
    private val line = "POST /posts/10/replies"

    private inner class Parts(
        test: TestScope,
        account: () -> Author? = { me },
    ) {
        val server = FakeServer(test)
        val news = PostNews()
        val replies = RepliesRepositoryImpl(server.api, server.app, news, account) { now }
        val changes = mutableListOf<PostChange>()

        init {
            test.backgroundScope.launch(UnconfinedTestDispatcher(test.testScheduler)) { news.changes.toList(changes) }
        }

        suspend fun waiting(): List<PendingReply> = replies.pending("10").first()
    }

    private fun stored(
        id: Int,
        body: String,
    ) = """{"data":${postJson(id, post = 10, root = false, parent = 1, body = body)}}"""

    @Test
    fun sendsOneAfterTheOtherAndTurnsIntoTheStoredReply() = runTest {
        val parts = Parts(this)
        val gate = CompletableDeferred<Unit>()
        parts.server.on(line) {
            gate.await()
            Answer(stored(5, "First"))
        }
        parts.server.on(line, stored(6, "Second"))
        parts.replies.send(post, "First", me)
        parts.replies.send(post, "Second", me)
        runCurrent()
        assertEquals(1, parts.server.count(line))
        assertEquals(listOf(PendingReply.State.Sending, PendingReply.State.Waiting), parts.waiting().map { it.state })
        gate.complete(Unit)
        runCurrent()
        assertTrue(parts.waiting().isEmpty())
        assertEquals(listOf("5", "6"), parts.changes.filterIsInstance<PostChange.Arrived>().map { it.post.id })
        assertEquals(2, parts.changes.count { it == PostChange.Replied("10", 1) })
    }

    @Test
    fun aRefusedReplyWaitsForThePerson() = runTest {
        val parts = Parts(this)
        parts.server.on(line, FakeServer.error("rate_limited"), 429).on(line, stored(5, "First"))
        parts.replies.send(post, "First", me)
        runCurrent()
        val failed = parts.waiting().single()
        assertNotNull(assertIs<PendingReply.State.Failed>(failed.state).retryAt)
        parts.replies.retry(failed.id)
        runCurrent()
        assertTrue(parts.waiting().isEmpty())
    }

    @Test
    fun looksForAReplyWhoseAnswerGotLost() = runTest {
        val parts = Parts(this)
        parts.server.offline(line).on(
            "GET /posts/10",
            threadJson(postJson(1, post = 10), postJson(5, post = 10, root = false, parent = 1, body = "First")),
        )
        parts.replies.send(post, "First", me)
        runCurrent()
        assertTrue(parts.waiting().isEmpty())
        assertEquals(
            "5",
            parts.changes
                .filterIsInstance<PostChange.Arrived>()
                .single()
                .post.id,
        )
        assertEquals(1, parts.server.count(line))
    }

    @Test
    fun anAnonymousReplyIsRememberedAsOwn() = runTest {
        val parts = Parts(this)
        parts.server.on(line, stored(5, "Secret"))
        parts.replies.send(post, "Secret", Author.Guest)
        runCurrent()
        assertEquals<Set<String>>(setOf("5"), parts.replies.ownGuestReplies.value)
    }

    @Test
    fun whatWaitsWhenTheLoginEndsBecomesADraftOfTheSamePersonOnly() = runTest {
        var account: Author? = me
        val parts = Parts(this) { account }
        parts.server.offline(line).on("GET /posts/10", threadJson(postJson(1, post = 10)))
        parts.replies.send(post, "Named", me)
        parts.replies.send(post, "Secret", Author.Guest)
        runCurrent()
        account = null
        SessionGeneration.advance()
        parts.replies.clearSession()
        assertTrue(parts.waiting().isEmpty())
        account = Author("8", "someone")
        assertEquals(ReplyDraft(), parts.replies.draft("10"))
        account = me
        assertEquals("Named", parts.replies.draft("10").text)
        // The thread that was open keeps its field while it closes.
        parts.replies.keep("10", ReplyDraft("More"))
        assertEquals("More", parts.replies.draft("10").text)
    }
}
