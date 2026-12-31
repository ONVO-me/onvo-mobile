package me.onvo.feature.stories.row

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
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
import me.onvo.core.error.AppError
import me.onvo.domain.stories.StoriesRepository
import me.onvo.domain.stories.StoryPublishing
import me.onvo.domain.stories.StoryTray
import me.onvo.feature.stories.FakeFollows
import me.onvo.feature.stories.FakeMutes
import me.onvo.feature.stories.FakeSession
import me.onvo.feature.stories.FakeStories
import me.onvo.feature.stories.calendar
import me.onvo.feature.stories.offline
import me.onvo.feature.stories.story

@OptIn(ExperimentalCoroutinesApi::class)
class StoryRowViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val stories = FakeStories(story("1", "a"), story("2", "a"), story("3", "b"), story("9", "me"), story("4", "c"))
    private val follows = FakeFollows()
    private val effects = mutableListOf<StoryRowEffect>()

    @BeforeTest
    fun start() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun stop() = Dispatchers.resetMain()

    private fun row(
        session: FakeSession = FakeSession(),
        mutes: FakeMutes = FakeMutes(),
        check: suspend TestScope.(StoryRowViewModel) -> Unit,
    ) = runTest(dispatcher) {
        val model = StoryRowViewModel(stories, session, follows, mutes, calendar = calendar())
        backgroundScope.launch { model.effects.collect { effects += it } }
        runCurrent()
        check(model)
    }

    @Test
    fun `the own ring stands alone and the others play in a row`() = row { model ->
        val state = model.state.value
        assertEquals("me", state.own?.id)
        assertEquals(listOf("a", "b", "c"), state.others.map { it.id })
        assertEquals(listOf("1", "2", "3", "4"), state.order(state.others.first()))
        assertEquals(listOf("9"), state.order(state.own!!))
    }

    @Test
    fun `quiet people go to the end and do not play by themselves`() = row(mutes = FakeMutes("b")) { model ->
        val state = model.state.value
        assertEquals(listOf("a", "c"), state.others.map { it.id })
        assertEquals(listOf("1", "2", "4"), state.order(state.others.first()))
        assertEquals(listOf("3"), state.order(state.muted.single()))
        model.onIntent(StoryRowIntent.Mute(state.muted.single(), false))
        model.onIntent(StoryRowIntent.Mute(state.others.first(), true))
        runCurrent()
        assertEquals(
            listOf("b", "c"),
            model.state.value.others
                .map { it.id },
        )
        assertEquals("a", (effects.single() as StoryRowEffect.Muted).person.id)
    }

    @Test
    fun `an ended story leaves by itself`() {
        stories.edit("4") { copy(expiresAt = createdAt + 5.minutes) }
        row { model ->
            advanceTimeBy(4 * 60_000L)
            assertEquals(3, model.state.value.others.size)
            advanceTimeBy(61_000)
            assertEquals(
                listOf("a", "b"),
                model.state.value.others
                    .map { it.id },
            )
        }
    }

    @Test
    fun `blocking takes a ring away and asks the server`() = row { model ->
        follows.block("a")
        runCurrent()
        assertEquals(
            listOf("b", "c"),
            model.state.value.others
                .map { it.id },
        )
        assertEquals(listOf(StoriesRepository.Reason.Changed), stories.refreshes)
    }

    @Test
    fun `a guest without stories sees no row`() {
        stories.tray.value = StoryTray(isLoaded = true)
        row(FakeSession(null)) { assertFalse(it.state.value.isVisible) }
        row { assertTrue(it.state.value.isVisible) }
        stories.tray.value = StoryTray(error = AppError.Network.NoConnection())
        row(FakeSession(null)) { assertFalse(it.state.value.isVisible) }
        row { assertTrue(it.state.value.hasFailed) }
    }

    @Test
    fun `the own ring shows how far the new story is`() = row(FakeSession(isPlus = true)) { model ->
        assertTrue(model.state.value.canAdd)
        assertNull(model.state.value.progress)
        stories.publishing.value = StoryPublishing.Uploading(0.5f, 1, 2)
        runCurrent()
        assertEquals(0.45f, model.state.value.progress)
        assertFalse(model.state.value.canAdd)
        stories.publishing.value = StoryPublishing.Sharing
        runCurrent()
        assertEquals(0.95f, model.state.value.progress)
    }

    @Test
    fun `a story that could not be deleted says so`() = row { model ->
        model.onIntent(StoryRowIntent.AskToDelete(story("9", "me")))
        stories.deleteAnswer = offline
        model.onIntent(StoryRowIntent.Delete)
        runCurrent()
        assertNull(model.state.value.deleting)
        assertEquals(listOf<StoryRowEffect>(StoryRowEffect.DeleteFailed), effects)
    }
}
