package me.onvo.feature.stories.sheets

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.state.LoadState
import me.onvo.domain.stories.StoryComment
import me.onvo.feature.stories.FakeFollows
import me.onvo.feature.stories.FakeSession
import me.onvo.feature.stories.FakeStories
import me.onvo.feature.stories.author
import me.onvo.feature.stories.calendar
import me.onvo.feature.stories.epoch
import me.onvo.feature.stories.notFound
import me.onvo.feature.stories.offline
import me.onvo.feature.stories.story

@OptIn(ExperimentalCoroutinesApi::class)
class CommentsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val stories = FakeStories(story("1"))
    private val follows = FakeFollows()
    private val effects = mutableListOf<CommentsEffect>()
    private val answer = StoryComment("c2", author("b"), "Me too", epoch - 5.seconds)
    private val first = StoryComment("c1", author("a"), "Nice", epoch - 60.seconds, replies = persistentListOf(answer))

    @BeforeTest
    fun start() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun stop() = Dispatchers.resetMain()

    private fun comments(
        isClosed: Boolean = false,
        check: suspend TestScope.(CommentsViewModel) -> Unit,
    ) = runTest(dispatcher) {
        val model = CommentsViewModel("1", isClosed, stories, FakeSession(), follows, calendar())
        backgroundScope.launch { model.effects.collect { effects += it } }
        runCurrent()
        check(model)
    }

    private fun CommentsViewModel.write(text: String) {
        onIntent(CommentsIntent.Write(text))
        onIntent(CommentsIntent.Send)
    }

    @Test
    fun `comments go out one after the other`() = comments { model ->
        val gate = CompletableDeferred<Unit>()
        stories.commentAnswer = { body, _, _ ->
            gate.await()
            AppResult.success(StoryComment("saved-$body", author("me"), body, epoch))
        }
        model.write("one")
        model.write("two")
        runCurrent()
        assertEquals(listOf("one"), stories.sentComments)
        assertEquals(
            listOf("one", "two"),
            model.state.value.pending
                .map { it.body },
        )
        gate.complete(Unit)
        runCurrent()
        assertTrue(
            model.state.value.pending
                .isEmpty(),
        )
        assertEquals(
            listOf("saved-one", "saved-two"),
            model.state.value.rows
                .map { it.id },
        )
    }

    @Test
    fun `an answer stands below its comment`() {
        stories.commentsAnswer = AppResult.success(persistentListOf(first))
        comments { model ->
            model.onIntent(CommentsIntent.Answer(first))
            model.write("three")
            assertNull(model.state.value.target)
            runCurrent()
            assertEquals(
                listOf("c2", "saved-three"),
                model.state.value.rows
                    .single()
                    .replies
                    .map { it.id },
            )
            assertEquals(3, model.state.value.count)
        }
    }

    @Test
    fun `a comment that arrived without an answer is not there twice`() = comments { model ->
        stories.commentAnswer = { body, _, _ ->
            stories.commentsAnswer = AppResult.success(persistentListOf(StoryComment("x", author("me"), body, epoch - 3.seconds)))
            offline
        }
        model.write("hello")
        runCurrent()
        assertTrue(
            model.state.value.pending
                .isEmpty(),
        )
        assertEquals(
            listOf("x"),
            model.state.value.rows
                .map { it.id },
        )
    }

    @Test
    fun `an old comment with the same words is another one`() = comments { model ->
        stories.commentsAnswer = AppResult.success(persistentListOf(StoryComment("x", author("me"), "hello", epoch - 90.seconds)))
        stories.commentAnswer = { _, _, _ -> offline }
        model.write("hello")
        runCurrent()
        val waiting =
            model.state.value.pending
                .single()
        assertTrue(waiting.hasFailed)
        stories.commentAnswer = { body, _, _ -> AppResult.success(StoryComment("y", author("me"), body, epoch)) }
        model.onIntent(CommentsIntent.Retry(waiting.id))
        runCurrent()
        assertEquals(
            listOf("x", "y"),
            model.state.value.rows
                .map { it.id },
        )
    }

    @Test
    fun `words for a comment that is gone return to the field`() = comments { model ->
        stories.commentAnswer = { _, _, _ -> AppResult.Failure(AppError.Network.ClientError(400)) }
        model.onIntent(CommentsIntent.Answer(first))
        model.write("hello")
        model.onIntent(CommentsIntent.Write("more"))
        runCurrent()
        assertEquals("hello\nmore", model.state.value.draft)
        assertEquals(CommentProblem.ParentGone, model.state.value.problem)
        assertTrue(
            model.state.value.pending
                .isEmpty(),
        )
    }

    @Test
    fun `an ended story closes the field and keeps the words`() = comments { model ->
        stories.commentAnswer = { _, _, _ -> notFound }
        model.write("one")
        model.write("two")
        runCurrent()
        assertTrue(model.state.value.isClosed)
        assertEquals(listOf("one"), stories.sentComments)
        assertEquals(
            listOf(true, false),
            model.state.value.pending
                .map { it.hasFailed },
        )
        assertFalse(model.state.value.canSend)
    }

    @Test
    fun `too many in a row says so`() = comments { model ->
        stories.commentAnswer = { _, _, _ -> AppResult.Failure(AppError.Network.RateLimited()) }
        model.write("one")
        runCurrent()
        assertEquals(CommentProblem.TooFast, model.state.value.problem)
        model.onIntent(
            CommentsIntent.Discard(
                model.state.value.pending
                    .single()
                    .id,
            ),
        )
        assertTrue(
            model.state.value.pending
                .isEmpty(),
        )
    }

    @Test
    fun `the last tap on a heart wins`() {
        stories.commentsAnswer = AppResult.success(persistentListOf(first))
        comments { model ->
            val gate = CompletableDeferred<Unit>()
            stories.likeAnswer = {
                gate.await()
                AppResult.success(Unit)
            }
            repeat(3) {
                model.onIntent(
                    CommentsIntent.ToggleLike(
                        model.state.value.rows
                            .single(),
                    ),
                )
            }
            runCurrent()
            // An answer that does not know the like yet does not take it back.
            model.onIntent(CommentsIntent.Look)
            runCurrent()
            assertTrue(
                model.state.value.rows
                    .single()
                    .liked,
            )
            gate.complete(Unit)
            runCurrent()
            assertEquals(listOf(true), stories.commentLikes)
            assertEquals(
                1,
                model.state.value.rows
                    .single()
                    .likes,
            )
        }
    }

    @Test
    fun `a refused like is taken back`() {
        stories.commentsAnswer = AppResult.success(persistentListOf(first))
        comments { model ->
            stories.likeAnswer = { offline }
            model.onIntent(CommentsIntent.ToggleLike(answer))
            assertTrue(
                model.state.value.rows
                    .single()
                    .replies
                    .single()
                    .liked,
            )
            runCurrent()
            assertFalse(
                model.state.value.rows
                    .single()
                    .replies
                    .single()
                    .liked,
            )
            assertEquals(listOf<CommentsEffect>(CommentsEffect.LikeFailed), effects)
        }
    }

    @Test
    fun `blocked people are not there`() {
        stories.commentsAnswer = AppResult.success(persistentListOf(first))
        follows.block("b")
        comments {
            assertTrue(
                it.state.value.rows
                    .single()
                    .replies
                    .isEmpty(),
            )
        }
    }

    @Test
    fun `a failure is not an empty list`() {
        stories.commentsAnswer = offline
        comments { assertIs<LoadState.Failed>(it.state.value.comments) }
    }

    @Test
    fun `there is room for a thousand units`() = comments { model ->
        model.onIntent(CommentsIntent.Write("a".repeat(1000) + "  "))
        assertTrue(model.state.value.canSend)
        model.onIntent(CommentsIntent.Write("a".repeat(1001)))
        assertFalse(model.state.value.canSend)
        assertEquals(-1, model.state.value.left)
    }
}
