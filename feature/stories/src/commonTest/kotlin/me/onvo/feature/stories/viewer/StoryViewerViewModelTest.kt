package me.onvo.feature.stories.viewer

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.result.AppResult
import me.onvo.feature.stories.FakeDesk
import me.onvo.feature.stories.FakeFollows
import me.onvo.feature.stories.FakeSession
import me.onvo.feature.stories.FakeStories
import me.onvo.feature.stories.calendar
import me.onvo.feature.stories.notFound
import me.onvo.feature.stories.offline
import me.onvo.feature.stories.refused
import me.onvo.feature.stories.story
import me.onvo.navigation.AppLink
import me.onvo.navigation.Sheet

@OptIn(ExperimentalCoroutinesApi::class)
class StoryViewerViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val stories = FakeStories(story("1", "a"), story("2", "a"), story("3", "b"), story("9", "me"))
    private val follows = FakeFollows()
    private val desk = FakeDesk()
    private val drafts = StoryDrafts()
    private val effects = mutableListOf<StoryViewerEffect>()

    @BeforeTest
    fun start() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun stop() = Dispatchers.resetMain()

    private fun viewer(
        target: Sheet.Story = Sheet.Story("1", listOf("1", "2", "3")),
        session: FakeSession = FakeSession(),
        check: suspend TestScope.(StoryViewerViewModel) -> Unit,
    ) {
        val testDispatcher = StandardTestDispatcher(TestCoroutineScheduler())
        Dispatchers.setMain(testDispatcher)
        runTest(testDispatcher) {
            val model = StoryViewerViewModel(target, stories, session, follows, desk, drafts, { currentTime }, calendar())
            backgroundScope.launch { model.effects.collect { effects += it } }
            runCurrent()
            check(model)
        }
    }

    private fun StoryViewerViewModel.current() = state.value.playback?.current

    @Test
    fun `plays one after the other and closes behind the last`() = viewer { model ->
        for (id in listOf("1", "2", "3")) {
            assertEquals(id, model.current())
            // Nothing moves before the picture is there.
            advanceTimeBy(20_000)
            assertEquals(id, model.current())
            model.onIntent(StoryViewerIntent.Ready(id))
            advanceTimeBy(StoryPlayback.LENGTH - 1)
            assertEquals(id, model.current())
            advanceTimeBy(2)
        }
        assertEquals(listOf<StoryViewerEffect>(StoryViewerEffect.Close), effects)
        assertEquals(listOf("1" to true, "2" to true, "3" to true), stories.seen)
    }

    @Test
    fun `a glance does not count and a guest is not told about`() = viewer(session = FakeSession(null)) { model ->
        model.onIntent(StoryViewerIntent.Ready("1"))
        advanceTimeBy(200)
        model.onIntent(StoryViewerIntent.Next)
        model.onIntent(StoryViewerIntent.Ready("2"))
        advanceTimeBy(500)
        assertEquals(listOf("2" to false), stories.seen)
    }

    @Test
    fun `a pause keeps the rest of the time`() = viewer { model ->
        model.onIntent(StoryViewerIntent.Ready("1"))
        advanceTimeBy(5_000)
        model.onIntent(StoryViewerIntent.Pause(StoryPause.Hold, true))
        advanceTimeBy(60_000)
        assertEquals("1", model.current())
        model.onIntent(StoryViewerIntent.Pause(StoryPause.Hold, false))
        advanceTimeBy(2_500)
        assertEquals("1", model.current())
        advanceTimeBy(200)
        assertEquals("2", model.current())
    }

    @Test
    fun `knows who comes next to the person on screen`() = viewer { model ->
        assertEquals(
            "3",
            model.state.value.after
                ?.id,
        )
        assertNull(model.state.value.before)
        model.onIntent(StoryViewerIntent.NextPerson)
        runCurrent()
        assertEquals("3", model.current())
        assertEquals(
            "a",
            model.state.value.before
                ?.person,
        )
        assertTrue("1" in model.state.value.stories, "the neighbour can be drawn at once")
    }

    @Test
    fun `a story that ends while it is shown says so`() {
        stories.edit("1") { copy(expiresAt = createdAt + 3.seconds) }
        viewer { model ->
            assertFalse(model.state.value.isOver("1"))
            advanceTimeBy(3_200)
            assertTrue(model.state.value.isOver("1"))
            assertEquals("1", model.current())
        }
    }

    @Test
    fun `a link says why there is nothing`() {
        viewer(Sheet.Story("77")) { assertEquals(StoryAbsence.Unavailable, it.state.value.absence) }
        viewer(Sheet.Story("1", owner = "somebody")) { assertEquals(StoryAbsence.Unavailable, it.state.value.absence) }
        viewer(Sheet.Story("1", owner = "UserA")) { assertNull(it.state.value.absence) }
        viewer(Sheet.Story("1", owner = "userme")) { assertNull(it.state.value.absence) }
        stories.openAnswer = offline
        viewer { assertEquals(StoryAbsence.Failed, it.state.value.absence) }
        desk.isOnline = false
        viewer { model ->
            assertEquals(StoryAbsence.Offline, model.state.value.absence)
            stories.openAnswer = null
            model.onIntent(StoryViewerIntent.Load)
            runCurrent()
            assertEquals("1", model.current())
        }
    }

    @Test
    fun `an ended story opens for its author only`() {
        stories.edit("1") { copy(expiresAt = createdAt) }
        stories.edit("9") { copy(expiresAt = createdAt) }
        viewer(Sheet.Story("1")) { assertEquals(StoryAbsence.Unavailable, it.state.value.absence) }
        viewer(Sheet.Story("9")) {
            assertEquals("9", it.current())
            assertTrue(it.state.value.isOver("9"))
        }
    }

    @Test
    fun `an alert opens its list after a moment`() {
        viewer(Sheet.Story("1", panel = AppLink.StoryPanel.Comments)) { model ->
            assertNull(model.state.value.panel)
            advanceTimeBy(500)
            assertEquals(StoryPanel.Comments, model.state.value.panel)
            assertTrue(
                StoryPause.Sheet in
                    model.state.value.playback!!
                        .pauses,
            )
        }
        // Who looked is nobody's business but the author's.
        viewer(Sheet.Story("1", panel = AppLink.StoryPanel.Viewers)) { model ->
            advanceTimeBy(500)
            assertNull(model.state.value.panel)
        }
    }

    @Test
    fun `an answer goes out once and its words go`() = viewer { model ->
        val gate = CompletableDeferred<Unit>()
        desk.replyAnswer = {
            gate.await()
            AppResult.success(Unit)
        }
        model.onIntent(StoryViewerIntent.Ready("1"))
        model.onIntent(StoryViewerIntent.Write(" hello "))
        model.onIntent(StoryViewerIntent.SendReply)
        model.onIntent(StoryViewerIntent.SendReply)
        advanceTimeBy(30_000)
        assertEquals("1", model.current(), "it waits for the answer")
        gate.complete(Unit)
        runCurrent()
        assertEquals(listOf("1" to "hello"), desk.replies)
        assertEquals("", model.state.value.draft)
        assertTrue(effects.single() is StoryViewerEffect.ReplySent)
    }

    @Test
    fun `a refused answer keeps its words`() = viewer { model ->
        desk.replyAnswer = { refused }
        model.onIntent(StoryViewerIntent.Write("hello"))
        model.onIntent(StoryViewerIntent.SendReply)
        runCurrent()
        assertEquals(ReplyProblem.NotAccepted, model.state.value.replyProblem)
        assertEquals("hello", model.state.value.draft)
        model.onIntent(StoryViewerIntent.Next)
        assertNull(model.state.value.replyProblem)
        assertEquals("", model.state.value.draft)
        model.onIntent(StoryViewerIntent.Back)
        assertEquals("hello", model.state.value.draft)
        assertEquals(mapOf("1" to "hello"), drafts.of("me"))
        assertEquals(emptyMap(), drafts.of("other"))
    }

    @Test
    fun `an answer to a story that is gone says so`() = viewer { model ->
        desk.replyAnswer = { notFound }
        model.onIntent(StoryViewerIntent.React("x"))
        runCurrent()
        assertTrue(model.state.value.isOver("1"))
        assertEquals(listOf<StoryViewerEffect>(StoryViewerEffect.Tell(StoryNews.EndedBeforeReply)), effects)
    }

    @Test
    fun `likes need a network and an account`() = viewer { model ->
        model.onIntent(StoryViewerIntent.ToggleLike)
        runCurrent()
        assertTrue(
            model.state.value.story!!
                .liked,
        )
        desk.isOnline = false
        model.onIntent(StoryViewerIntent.ToggleLike)
        runCurrent()
        assertTrue(
            model.state.value.story!!
                .liked,
        )
        assertEquals(listOf<StoryViewerEffect>(StoryViewerEffect.Tell(StoryNews.Offline)), effects)
    }

    @Test
    fun `blocking somebody leaves their stories`() = viewer { model ->
        model.onIntent(StoryViewerIntent.Ask(StoryQuestion.Block))
        follows.block("a")
        runCurrent()
        assertEquals("3", model.current())
        assertNull(model.state.value.question)
        assertTrue(
            model.state.value.playback!!
                .pauses
                .isEmpty(),
        )
    }

    @Test
    fun `deleting goes on to the next own story or closes`() = viewer(Sheet.Story("9")) { model ->
        model.onIntent(StoryViewerIntent.Ask(StoryQuestion.Delete))
        stories.deleteAnswer = offline
        model.onIntent(StoryViewerIntent.Delete)
        runCurrent()
        assertEquals(listOf<StoryViewerEffect>(StoryViewerEffect.Tell(StoryNews.DeleteFailed)), effects)
        assertTrue(
            model.state.value.playback!!
                .pauses
                .isEmpty(),
        )
        stories.deleteAnswer = AppResult.success(Unit)
        model.onIntent(StoryViewerIntent.Delete)
        runCurrent()
        assertEquals(StoryViewerEffect.Close, effects.last())
    }

    @Test
    fun `another own story needs a place`() {
        viewer(Sheet.Story("9")) { assertFalse(it.state.value.canAdd) }
        viewer(Sheet.Story("9"), FakeSession(isPlus = true)) { assertTrue(it.state.value.canAdd) }
    }
}
