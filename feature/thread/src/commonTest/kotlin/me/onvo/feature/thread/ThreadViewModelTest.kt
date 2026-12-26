package me.onvo.feature.thread

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.people.Author
import me.onvo.domain.posts.EngagementKind
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostChange
import me.onvo.domain.posts.ReplyTree
import me.onvo.domain.posts.ThreadPage
import me.onvo.testkit.people.FakeSession
import me.onvo.testkit.posts.FakeEngagement
import me.onvo.testkit.posts.FakePosts
import me.onvo.testkit.posts.FakeReplies
import me.onvo.testkit.posts.SamplePosts

@OptIn(ExperimentalCoroutinesApi::class)
class ThreadViewModelTest {
    private val samples = SamplePosts()
    private val posts = FakePosts(listOf(samples.text))
    private val engagement = FakeEngagement()
    private val replies = FakeReplies()
    private val time = TestTimeSource()

    @BeforeTest
    fun start() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        answer(samples.text, *samples.replies.take(5).toTypedArray())
    }

    @AfterTest
    fun end() = Dispatchers.resetMain()

    private fun page(
        vararg rows: Post,
        next: String? = null,
    ) = AppResult.success(ThreadPage(rows.toList().toImmutableList(), next))

    private fun answer(vararg rows: Post) {
        posts.onThread = { _, _, _ -> page(*rows) }
    }

    private fun model(
        focus: String? = null,
        writes: Boolean = false,
        me: Author? = samples.me,
    ) = ThreadViewModel("1", focus, writes, posts, engagement, replies, FakeSession(me), time)

    private fun TestScope.effects(model: ThreadViewModel): List<ThreadEffect> = mutableListOf<ThreadEffect>().also { seen ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.effects.toList(seen) }
    }

    private val ThreadViewModel.ids: List<String> get() = state.value.rows.map { it.id }

    @Test
    fun `the post of the list is there before its replies`() = runTest {
        val gate = CompletableDeferred<Unit>()
        posts.onThread = { _, _, _ ->
            gate.await()
            page(samples.text, samples.replies[0])
        }
        val model = model()
        assertEquals(
            "1",
            model.state.value.post
                ?.id,
        )
        assertEquals(false, model.state.value.hasReplies)
        gate.complete(Unit)
        assertEquals(listOf("21"), model.ids)
        assertEquals(listOf("open 1"), engagement.reports)
        assertTrue("opened 1" in posts.sent)
    }

    @Test
    fun `a post that is gone closes the page for good`() = runTest {
        for (status in listOf(401, 403, 404)) {
            posts.onThread = { _, _, _ -> AppResult.failure(AppError.Network.ClientError(status)) }
            val model = model()
            assertEquals(ThreadPhase.Unavailable, model.state.value.phase)
            assertNull(model.state.value.post)
        }
    }

    @Test
    fun `without a connection the known post stays and its replies can be asked for again`() = runTest {
        posts.onThread = { _, _, _ -> AppResult.failure(AppError.Network.NoConnection()) }
        val model = model()
        assertEquals(
            "1",
            model.state.value.post
                ?.id,
        )
        assertTrue(model.state.value.moreFailed)
        answer(samples.text, samples.replies[0])
        model.onIntent(ThreadIntent.LoadMore)
        assertEquals(listOf("21"), model.ids)
        assertEquals(false, model.state.value.moreFailed)
    }

    @Test
    fun `a link leads to its reply once also when it is on a later page`() = runTest {
        val wanted = samples.replies[5]
        posts.onThread =
            { _, _, focus -> if (focus == null) page(samples.text, samples.replies[0], next = "a") else page(samples.text, wanted) }
        val model = model(focus = wanted.id, writes = true)
        val effects = effects(model)
        assertTrue(wanted.id in model.ids)
        assertEquals(
            wanted.id,
            model.state.value.writing.target
                ?.id,
            "what is written answers it",
        )
        model.onIntent(ThreadIntent.Refresh)
        assertEquals(1, effects.count { it == ThreadEffect.ScrollTo(wanted.id, highlights = true) })
        model.onIntent(ThreadIntent.Appeared(isAtEnd = false))
        assertTrue(ThreadEffect.OpenKeyboard in effects)
    }

    @Test
    fun `later pages follow and a repeated cursor ends the list`() = runTest {
        posts.onThread = { _, cursor, _ ->
            when (cursor) {
                null -> page(samples.text, samples.replies[0], next = "a")
                else -> page(samples.replies[0], samples.replies[3], next = "a")
            }
        }
        val model = model()
        assertTrue(model.state.value.hasMore)
        model.onIntent(ThreadIntent.LoadMore)
        assertEquals(listOf("21", "24"), model.ids)
        assertEquals(false, model.state.value.hasMore)
    }

    @Test
    fun `another order loads everything`() = runTest {
        posts.onThread = { _, cursor, _ ->
            when (cursor) {
                null -> page(samples.text, samples.replies[0], next = "a")
                "a" -> page(samples.replies[3], next = "b")
                else -> page(samples.replies[4])
            }
        }
        val model = model()
        model.onIntent(ThreadIntent.Sort(ReplySort.Newest))
        assertEquals(listOf("25", "24", "21"), model.ids)
        assertEquals(false, model.state.value.hasMore)
    }

    @Test
    fun `a sent reply waits in its place and the field is free again`() = runTest {
        val model = model()
        model.onIntent(ThreadIntent.Answer(samples.replies[3]))
        model.onIntent(ThreadIntent.Write("  Three weeks  "))
        model.onIntent(ThreadIntent.Send)
        val sent = replies.all.value.single()
        assertEquals("Three weeks" to "24", sent.body to sent.parentId)
        assertEquals(model.ids.indexOf("24") + 1, model.ids.indexOf(sent.id))
        assertEquals("", model.state.value.writing.text)
        assertNull(model.state.value.writing.target)
        model.onIntent(ThreadIntent.TakeBack(sent.id))
        assertEquals("Three weeks", model.state.value.writing.text)
        assertEquals(
            "24",
            model.state.value.writing.target
                ?.id,
        )
        assertTrue(sent.id !in model.ids)
    }

    @Test
    fun `an anonymous reply carries no name`() = runTest {
        val model = model()
        model.onIntent(ThreadIntent.SwitchIdentity)
        model.onIntent(ThreadIntent.Write("psst"))
        model.onIntent(ThreadIntent.Send)
        assertTrue(
            replies.all.value
                .single()
                .isAnonymous,
        )
    }

    @Test
    fun `nothing empty or too long is sent`() = runTest {
        val model = model()
        for (text in listOf("   ", "x".repeat(5001))) {
            model.onIntent(ThreadIntent.Write(text))
            model.onIntent(ThreadIntent.Send)
        }
        assertTrue(replies.all.value.isEmpty())
    }

    @Test
    fun `a draft survives the page`() = runTest {
        val model = model()
        model.onIntent(ThreadIntent.Write("Half a thought"))
        model.onIntent(ThreadIntent.Left)
        assertEquals(
            "Half a thought",
            model()
                .state.value.writing.text,
        )
    }

    @Test
    fun `deleting the post closes the page and hiding it does so only on screen`() = runTest {
        val model = model()
        val effects = effects(model)
        posts.announce(PostChange.Hidden("1"))
        assertTrue(ThreadEffect.Close !in effects)
        model.onIntent(ThreadIntent.Appeared(isAtEnd = false))
        posts.announce(PostChange.Removed("1"))
        assertEquals(ThreadEffect.Close, effects.last())
        assertEquals(ThreadPhase.Unavailable, model.state.value.phase)
    }

    @Test
    fun `a reply that goes takes its place in the field along`() = runTest {
        val model = model()
        model.onIntent(ThreadIntent.Answer(samples.replies[3]))
        posts.announce(PostChange.RemovedReply("24", "1"))
        assertTrue("24" !in model.ids)
        assertNull(model.state.value.writing.target)
    }

    @Test
    fun `new replies are announced to somebody further up`() = runTest {
        val model = model()
        time += 61.seconds
        answer(samples.text, *samples.replies.take(5).toTypedArray(), samples.reply(40, "1", samples.person("p-8")))
        model.onIntent(ThreadIntent.Appeared(isAtEnd = false))
        assertEquals("40", model.state.value.firstNew)
        model.onIntent(ThreadIntent.SawNew)
        assertNull(model.state.value.firstNew)
    }

    @Test
    fun `a like on a reply shows at once`() = runTest {
        val model = model()
        engagement.toggle(EngagementKind.Like, samples.replies[0])
        val row =
            model.state.value.rows
                .first()
                .row as ReplyTree.Row.Reply
        assertTrue(row.post.viewer.liked)
    }

    @Test
    fun `what arrives while the page loads is not lost`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val model = model()
        posts.onThread = { _, _, _ ->
            gate.await()
            page(samples.text, *samples.replies.take(2).toTypedArray())
        }
        model.onIntent(ThreadIntent.Refresh)
        posts.announce(PostChange.Arrived(samples.reply(41, "1", samples.me)))
        gate.complete(Unit)
        assertEquals("41", model.ids.last())
    }
}
