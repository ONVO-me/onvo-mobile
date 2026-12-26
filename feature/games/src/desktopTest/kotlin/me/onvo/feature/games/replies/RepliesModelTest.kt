package me.onvo.feature.games.replies

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.result.AppResult
import me.onvo.domain.games.CommentResult
import me.onvo.feature.games.page.PageWorld
import me.onvo.feature.games.page.comment
import me.onvo.feature.games.page.mosslight
import me.onvo.feature.games.page.notFound
import me.onvo.feature.games.page.offline

@OptIn(ExperimentalCoroutinesApi::class)
class RepliesModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val notices = mutableListOf<RepliesNotice>()

    @BeforeTest
    fun start() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun stop() = Dispatchers.resetMain()

    private val world = PageWorld().apply { games.serve(mosslight()) }

    private fun TestScope.open(target: String? = null): GameRepliesViewModel {
        val model = world.run { GameRepliesViewModel("mosslight", target, games, comments, ratings, session, network) }
        backgroundScope.launch { model.effects.collect { notices += it } }
        runCurrent()
        return model
    }

    private fun GameRepliesViewModel.tell(intent: RepliesIntent) = onIntent(GameRepliesIntent.Replies(intent))

    @Test
    fun `a text that did not arrive stays with a reason until it is changed`() = runTest(dispatcher) {
        val model = open()
        model.tell(RepliesIntent.Write("Great game"))
        model.tell(RepliesIntent.Send)
        runCurrent()
        assertIs<ReplyProblem.Failed>(model.state.value.replies.problem)
        assertEquals("Great game", model.state.value.replies.draft.text)
        assertEquals(listOf<RepliesNotice>(RepliesNotice.NotSent), notices)
        model.tell(RepliesIntent.Write("Great game!"))
        runCurrent()
        assertNull(model.state.value.replies.problem)
    }

    @Test
    fun `a sent text leaves the field`() = runTest(dispatcher) {
        world.comments.onSend = { CommentResult.Sent(comment(9, mine = true)) }
        val model = open()
        model.tell(RepliesIntent.ReplyTo(comment(1)))
        model.tell(RepliesIntent.Write("Me too"))
        runCurrent()
        assertEquals(
            "1",
            model.state.value.replies.draft.parent
                ?.id,
        )
        model.tell(RepliesIntent.Send)
        runCurrent()
        assertEquals("", model.state.value.replies.draft.text)
        assertEquals(listOf<RepliesNotice>(RepliesNotice.Sent), notices)
    }

    @Test
    fun `an answer to a deleted comment says so next to the text`() = runTest(dispatcher) {
        world.comments.onSend = { CommentResult.ParentGone }
        val model = open()
        model.tell(RepliesIntent.Write("Me too"))
        model.tell(RepliesIntent.Send)
        runCurrent()
        assertEquals(ReplyProblem.ParentGone, model.state.value.replies.problem)
        assertEquals("Me too", model.state.value.replies.draft.text)
    }

    @Test
    fun `an empty text is not sent`() = runTest(dispatcher) {
        val model = open()
        model.tell(RepliesIntent.Write("   "))
        model.tell(RepliesIntent.Send)
        runCurrent()
        assertTrue(notices.isEmpty())
    }

    @Test
    fun `a like of a deleted comment is no failure of the like`() = runTest(dispatcher) {
        val model = open()
        world.comments.likeAnswer = AppResult.failure(notFound)
        model.tell(RepliesIntent.Like(comment(1)))
        world.comments.likeAnswer = AppResult.failure(notFound)
        runCurrent()
        world.comments.likeAnswer = AppResult.failure(offline)
        model.tell(RepliesIntent.Like(comment(2)))
        runCurrent()
        assertEquals(listOf(RepliesNotice.Gone, RepliesNotice.LikeFailed(offline)), notices)
    }

    @Test
    fun `a link finds a comment on a later page`() = runTest(dispatcher) {
        world.comments.pages = listOf(listOf(comment(30), comment(29)), listOf(comment(20), comment(19)), listOf(comment(5)))
        val model = open(target = "19")
        assertEquals("19", model.state.value.target)
        assertEquals(4, model.state.value.replies.discussion.comments.items.size)
        model.onIntent(GameRepliesIntent.Arrived)
        assertEquals("19", model.state.value.highlighted)
        assertNull(model.state.value.target)
        advanceTimeBy(3_000)
        runCurrent()
        assertNull(model.state.value.highlighted)
    }

    @Test
    fun `a link finds a reply and tries the threads of the reader first`() = runTest(dispatcher) {
        world.comments.pages = listOf(listOf(comment(30, replies = 1), comment(9, replies = 2), comment(8, mine = true, replies = 1)))
        world.comments.replies["8"] = listOf(comment(12))
        val model = open(target = "12")
        assertEquals("12", model.state.value.target)
        // The comment 30 is younger than the reply, so it can not hold it.
        assertEquals(listOf("8"), world.comments.opened)
    }

    @Test
    fun `a comment that is gone moves nothing and leaves the threads closed`() = runTest(dispatcher) {
        world.comments.pages = listOf(listOf(comment(9, replies = 2), comment(8, replies = 1)))
        val model = open(target = "12")
        assertNull(model.state.value.target)
        assertTrue(
            model.state.value.replies.discussion.openThreads
                .isEmpty(),
        )
    }

    @Test
    fun `a game that is gone takes no more words`() = runTest(dispatcher) {
        world.comments.error = notFound
        assertEquals(false, open().state.value.canWrite)
    }

    @Test
    fun `a comment that turned out to be gone leaves the list and says so`() = runTest(dispatcher) {
        world.comments.pages = listOf(listOf(comment(9), comment(8)))
        val model = open()
        model.tell(RepliesIntent.Forget(comment(9)))
        runCurrent()
        assertEquals(
            listOf("8"),
            model.state.value.replies.discussion.comments.items
                .map { it.id },
        )
        assertEquals(listOf<RepliesNotice>(RepliesNotice.Gone), notices)
    }
}
