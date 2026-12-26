package me.onvo.feature.stories.sheets

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.state.LoadState
import me.onvo.feature.stories.FakeStories
import me.onvo.feature.stories.refused
import me.onvo.feature.stories.story

@OptIn(ExperimentalCoroutinesApi::class)
class ActivityAndCaptionTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun start() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun stop() = Dispatchers.resetMain()

    @Test
    fun `the number of viewers is never smaller than the list`() = runTest(dispatcher) {
        val model = ActivityViewModel("a", FakeStories(story("a")))
        model.onIntent(ActivityIntent.Load)
        runCurrent()
        assertEquals(1, model.state.value.viewerCount)
        assertFalse(model.state.value.hidesSomebody)
    }

    @Test
    fun `people who look privately are only counted`() = runTest(dispatcher) {
        val model = ActivityViewModel("a", FakeStories(story("a").copy(views = 5)))
        model.onIntent(ActivityIntent.Load)
        runCurrent()
        assertEquals(5, model.state.value.viewerCount)
        assertTrue(model.state.value.hidesSomebody)
    }

    @Test
    fun `likes load when they are chosen and tell their own failure`() = runTest(dispatcher) {
        val model = ActivityViewModel("a", FakeStories(story("a")))
        assertIs<LoadState.Idle>(model.state.value.likers)
        model.onIntent(ActivityIntent.Choose(showsLikes = true))
        runCurrent()
        assertIs<LoadState.Failed>(model.state.value.likers)
        assertIs<LoadState.Idle>(model.state.value.viewers)
    }

    @Test
    fun `an empty caption is taken away`() = runTest(dispatcher) {
        val stories = FakeStories(story("a").copy(caption = "Old words"))
        val model = CaptionViewModel(stories.peek("a")!!, stories)
        assertFalse(model.state.value.canSave)
        model.onIntent(CaptionIntent.Write("  "))
        model.onIntent(CaptionIntent.Save)
        runCurrent()
        assertEquals(listOf<String?>(null), stories.captions)
        assertEquals(CaptionEffect.Close(isSaved = true), model.effects.first())
        assertNull(stories.captions.single())
    }

    @Test
    fun `changed words are asked about before they are lost`() = runTest(dispatcher) {
        val stories = FakeStories(story("a").copy(caption = "Old"))
        val model = CaptionViewModel(stories.peek("a")!!, stories)
        model.onIntent(CaptionIntent.Write("New"))
        model.onIntent(CaptionIntent.Close)
        assertTrue(model.state.value.asksToDiscard)
        model.onIntent(CaptionIntent.KeepEditing)
        assertEquals("New", model.state.value.text)
        model.onIntent(CaptionIntent.Close)
        model.onIntent(CaptionIntent.Discard)
        assertEquals(CaptionEffect.Close(isSaved = false), model.effects.first())
    }

    @Test
    fun `a refused caption stays in the field`() = runTest(dispatcher) {
        val stories = FakeStories(story("a")).apply { captionAnswer = refused }
        val model = CaptionViewModel(stories.peek("a")!!, stories)
        model.onIntent(CaptionIntent.Write("Hello"))
        model.onIntent(CaptionIntent.Save)
        runCurrent()
        assertTrue(model.state.value.hasFailed)
        assertEquals("Hello", model.state.value.text)
    }
}
