package me.onvo.data.questions

import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.io.files.Path
import kotlinx.io.files.SystemTemporaryDirectory
import me.onvo.core.error.AppError
import me.onvo.core.paging.Page
import me.onvo.core.paging.PageSource
import me.onvo.core.paging.PagedList
import me.onvo.core.result.AppResult
import me.onvo.data.TestServer
import me.onvo.data.api.ApiJson
import me.onvo.data.bearer
import me.onvo.data.chats.FakeSession
import me.onvo.data.chats.Recording
import me.onvo.data.chats.unused
import me.onvo.data.json
import me.onvo.data.session.accountOf
import me.onvo.data.text
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.people.Author
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostAttachment
import me.onvo.domain.posts.PostChange
import me.onvo.domain.posts.PostsRepository
import me.onvo.domain.questions.AnswerOutcome
import me.onvo.domain.questions.AskProblem
import me.onvo.domain.questions.Question
import me.onvo.domain.questions.QuestionDraft
import me.onvo.domain.questions.SenderHint
import me.onvo.domain.session.SessionGeneration
import me.onvo.domain.session.SessionState

@OptIn(ExperimentalCoroutinesApi::class)
class QuestionsRepositoryTest {
    private class FakePosts : PostsRepository by unused<PostsRepository>() {
        var newest = emptyList<Post>()
        val announced = mutableListOf<PostChange>()

        override fun byUser(
            user: String,
            includeReplies: Boolean,
        ): PageSource<Post> = PageSource { AppResult.success(Page(newest)) }

        override suspend fun load(postId: String): AppResult<Post, AppError> =
            newest.firstOrNull { it.postId == postId }?.let { AppResult.success(it) } ?: AppResult.failure(AppError.Network.NoConnection())

        override fun announce(change: PostChange) {
            announced += change
        }
    }

    private class World(
        private val test: TestScope,
    ) {
        private val dispatcher = StandardTestDispatcher(test.testScheduler)
        private val job = Job()
        val scope = CoroutineScope(dispatcher + job)
        val session = FakeSession()
        val posts = FakePosts()
        var inbox = listOf(9 to "k1", 7 to null, 5 to "k1")
        var archive = listOf(6 to "k2")
        var refusal: Pair<Int, String>? = null
        var isOffline = false

        /** The request arrives, and its answer does not. */
        var losesAnswer = false
        val requests = mutableListOf<String>()
        val server = TestServer(dispatcher) { answer(it) }
        private val folder = Path(SystemTemporaryDirectory, "onvo-answers-${Random.nextLong()}")
        var questions = make()

        private fun make() = QuestionsRepositoryImpl(server.api, session, accountOf(server.storage), posts, folder, dispatcher, scope)

        fun restart() {
            questions = make()
            test.runCurrent()
        }

        private suspend fun MockRequestHandleScope.answer(request: HttpRequestData): HttpResponseData {
            val path = request.url.encodedPath.removePrefix("/v3/")
            requests += "${request.method.value} $path ${request.text()}".trim()
            if (isOffline) throw IOException("No connection")
            val query = request.url.parameters
            if (request.method.value != "GET") {
                refusal?.let { (status, code) -> return json(TestServer.refusal(code), status) }
                if (losesAnswer) throw IOException("Lost")
                return json("""{"data":{"id":1,"post_id":"70","reply_id":"71"}}""")
            }
            val rows =
                when {
                    path == "posts/sent" -> listOf(row(4, null, """"sent_status":{"answered":false}"""))
                    query["message_id"] != null ->
                        (inbox + archive).filter { "${it.first}" == query["message_id"] }.map {
                            row(
                                it.first,
                                it.second,
                            )
                        }
                    query["archived"] == "1" -> archive.map { row(it.first, it.second, """"is_archived":true""") }
                    else -> inbox.map { row(it.first, it.second) }
                }
            return json("""{"data":{"items":[${rows.joinToString(",")}],"has_more":false,"next_cursor":null}}""")
        }

        private fun row(
            id: Int,
            key: String?,
            more: String? = null,
        ) = listOfNotNull(
            """"id":"$id","body":"q$id","is_anonymous":true,"created_at":"2026-12-24T12:00:0${id}Z"""",
            key?.let { """"sender_vuse":"$it"""" },
            more,
        ).joinToString(",", "{", "}")

        fun signIn(account: String = "1") {
            server.signIn(account)
            SessionGeneration.advance()
            session.state.value = SessionState.Member(Author(account, "user$account"))
            test.runCurrent()
        }

        fun signOut() {
            server.storage.clear()
            SessionGeneration.advance()
            session.state.value = SessionState.SignedOut
            test.runCurrent()
        }

        fun <T> run(work: suspend () -> T): T {
            val result = scope.async { work() }
            test.runCurrent()
            repeat(20) { if (!result.isCompleted) test.advanceTimeBy(1.seconds) }
            test.runCurrent()
            @Suppress("DEPRECATION")
            return result.getCompleted()
        }

        fun open(list: PagedList<Question>) = run { list.load().join() }

        fun close() = job.cancel()
    }

    private fun test(work: suspend World.() -> Unit) = runTest {
        val world = World(this)
        try {
            world.signIn()
            world.work()
        } finally {
            world.close()
        }
    }

    private fun answered(question: Question) = Post(
        id = "71",
        postId = "70",
        body = "Yes",
        question = Post.Question(question.id, question.body),
        createdAt = question.createdAt,
    )

    private val PagedList<Question>.ids get() = items.map { it.id }

    @Test
    fun recordings() {
        val inbox = Recording.data("questions/inbox").list("items") { it.question() }
        assertEquals(11, inbox.size)
        assertEquals(SenderHint.Locked, inbox[0].hint)
        assertNull(inbox[0].author, "A guest is nobody")
        assertTrue(inbox.any { it.isFlagged })
        val named = Recording.data("questions/inbox-isla").list("items") { it.question() }.first()
        assertFalse(named.isAnonymous)
        assertNotNull(named.author)
        assertNull(named.hint)
        assertTrue(
            Recording
                .data("questions/inbox-archived")
                .list("items") { it.question() }
                .single()
                .isArchived,
        )
        val sent = Recording.data("questions/sent").list("items") { it.question() }.single()
        assertEquals(false, sent.sent?.answered)
        assertNull(sent.sent?.delivery, "Locked without ONVO Plus")
        val place = Recording.data("questions/sender-location-plus").senderLocation()
        assertEquals("US", place.country)
        assertFalse(place.isPrecise)
    }

    /** A missing flag must never put a name on an anonymous question. */
    @Test
    fun whoAskedStaysHiddenWhenInDoubt() {
        val question = Recording.row("""{"id":"1","created_at":"2026-12-24T12:00:00Z"}""").question()
        assertTrue(question.isAnonymous)
        assertFalse(question.canBlockSender)
    }

    @Test
    fun requestsAreTheRecordedOnes() = test {
        suspend fun same(
            name: String,
            call: suspend () -> Unit,
        ) {
            run { call() }
            val recorded = Recording.request("questions/$name")
            val sent = server.requests.last { it.method.value != "GET" }
            assertEquals(recorded.method, sent.method.value, name)
            assertEquals(recorded.path, sent.url.encodedPath, name)
            assertEquals(recorded.body, sent.text().takeIf { it.isNotEmpty() }?.let(ApiJson::parseToJsonElement), name)
        }
        same("write-seen") { questions.markSeen("374") }
        same("write-archive") { questions.setArchived("374", true) }
        same("write-unarchive") { questions.setArchived("374", false) }
        same("write-delete") { questions.delete("373") }
        same("write-unsend-plus") { questions.unsend("377") }
        same("write-ask-named") { questions.ask(QuestionDraft("isla", " Can I test the next build? ", isAnonymous = false)) }
        same("write-ask-signed-in") { questions.ask(QuestionDraft("isla", "Which stop is your favourite?")) }
        same("write-answer") { questions.answer("375", "Soon! I will send you a link this week.") }
    }

    @Test
    fun archivingMovesAQuestionToItsPlace() = test {
        open(questions.received)
        open(questions.archived)
        run { questions.setArchived("7", true) }
        assertEquals(listOf("9", "5"), questions.received.ids)
        assertEquals(listOf("7", "6"), questions.archived.ids)
        assertTrue(questions.peek("7")!!.isArchived)
        run { questions.setArchived("6", false) }
        assertEquals(listOf("9", "6", "5"), questions.received.ids, "Between the others, by date")
    }

    @Test
    fun aRefusedChangeComesBackToItsPlace() = test {
        open(questions.received)
        refusal = 500 to "x"
        run { questions.setArchived("7", true) }
        run { questions.delete("7") }
        run { questions.markSeen("7") }
        assertEquals(listOf("9", "7", "5"), questions.received.ids)
        assertFalse(questions.peek("7")!!.isSeen)
    }

    @Test
    fun seenGoesOutOnce() = test {
        open(questions.received)
        run { questions.markSeen("9") }
        run { questions.markSeen("9") }
        assertEquals(1, requests.count { it.startsWith("POST messages/seen") })
        assertTrue(questions.peek("9")!!.isSeen)
    }

    @Test
    fun aQuestionThatWasJustAnsweredCanNotBeTakenBack() = test {
        open(questions.sent)
        val reads = requests.count { it.startsWith("GET posts/sent") }
        refusal = 409 to "conflict"
        assertIs<AppResult.Failure<*>>(run { questions.unsend("4") })
        assertEquals(listOf("4"), questions.sent.ids)
        assertEquals(reads + 1, requests.count { it.startsWith("GET posts/sent") }, "Its row says something else now")
        refusal = null
        run { questions.unsend("4") }
        assertTrue(questions.sent.items.isEmpty())
    }

    @Test
    fun blockingASenderShowsOnAllTheirQuestions() = test {
        open(questions.received)
        run { questions.setSenderBlocked("9", true) }
        assertEquals("""POST mutes {"target_vuse":"k1","action":"mute"}""", requests.last())
        assertEquals(listOf(true, false, true), questions.received.items.map { it.isSenderBlocked })
        refusal = 500 to "x"
        run { questions.setSenderBlocked("9", false) }
        assertEquals(listOf(true, false, true), questions.received.items.map { it.isSenderBlocked })
        val before = requests.size
        assertIs<AppResult.Failure<*>>(run { questions.setSenderBlocked("7", true) }, "Old questions have no key")
        assertEquals(before, requests.size)
    }

    @Test
    fun anAnswerLeavesTheListsAndDeletesItsDraft() = test {
        open(questions.received)
        run { questions.drafts.save("9", "half") }
        assertEquals("half", run { questions.drafts.text("9") })
        assertEquals(AnswerOutcome.Published("70"), run { questions.answer("9", " Yes ") })
        assertEquals(listOf("7", "5"), questions.received.ids)
        assertNull(run { questions.drafts.text("9") })
    }

    /** The server can not tell a second attempt from a second answer. */
    @Test
    fun aLostAnswerIsLookedForAndNotSentAgain() = test {
        open(questions.received)
        losesAnswer = true
        assertIs<AnswerOutcome.Failed>(run { questions.answer("9", "Yes") })
        assertEquals(listOf("9", "7", "5"), questions.received.ids)
        assertEquals(1, requests.count { it.startsWith("POST messages/reply") })
        val question = questions.peek("9")!!
        posts.newest = listOf(answered(question))
        assertEquals(AnswerOutcome.Published("70"), run { questions.answer("9", "Yes") })
        assertEquals(listOf("7", "5"), questions.received.ids)
        assertEquals(1, posts.announced.size)
    }

    @Test
    fun whatIsGone() = test {
        open(questions.received)
        refusal = 404 to "not_found"
        val game = PostAttachment.Game(GameRef("slipstream", GameShareKind.Game).share)
        assertEquals(AnswerOutcome.AttachmentGone, run { questions.answer("9", "Yes", game) })
        assertEquals(3, questions.received.items.size)
        inbox = inbox.drop(1)
        assertEquals(AnswerOutcome.Gone, run { questions.answer("9", "Yes", game) })
        assertEquals(listOf("7", "5"), questions.received.ids)
    }

    @Test
    fun guestsCanAsk() = test {
        signOut()
        assertIs<AppResult.Success<*>>(run { questions.ask(QuestionDraft("isla", "Hi")) })
        assertNull(server.requests.last().bearer)
        refusal = 403 to "forbidden"
        val refused = run { questions.ask(QuestionDraft("isla", "Hi")) }
        assertEquals(AskProblem.Closed, AskProblem.of(assertIs<AppResult.Failure<AppError>>(refused).error))
        assertEquals(2, requests.count { it.startsWith("POST messages") }, "A refused question is not repeated")
    }

    @Test
    fun theNextAccountSeesNothingOfTheLast() = test {
        open(questions.received)
        run { questions.drafts.save("9", "secret") }
        signIn("5")
        assertTrue(questions.received.items.isEmpty())
        assertNull(run { questions.drafts.text("9") })
        signIn("1")
        assertNull(run { questions.drafts.text("9") }, "Deleted when somebody else signed in")
    }

    @Test
    fun draftsSurviveTheProcessAndNotTheSignOut() = test {
        run { questions.drafts.save("9", "half") }
        restart()
        assertEquals("half", run { questions.drafts.text("9") })
        signOut()
        signIn()
        restart()
        assertNull(run { questions.drafts.text("9") })
    }
}
