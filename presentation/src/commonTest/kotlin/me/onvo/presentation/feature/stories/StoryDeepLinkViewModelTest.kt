package me.onvo.presentation.feature.stories

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult

@OptIn(ExperimentalCoroutinesApi::class)
class StoryDeepLinkViewModelTest {
    private val mainDispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun loadsFoundStoryIntoReadyState() = runTest {
        val story = sampleStory(id = "42", authorId = "u1", authorUsername = "me")
        val repo = FakeStoriesRepository(storyById = mapOf("42" to AppResult.success(story)))
        val vm = StoryDeepLinkViewModel(repo, TestStoriesDispatchers(UnconfinedTestDispatcher(testScheduler)))

        vm.load("42")

        val state = assertIs<StoryDeepLinkState.Ready>(vm.state.value)
        assertEquals("42", state.story.id)
    }

    @Test
    fun nullStoryTransitionsToNotFoundInsteadOfSilentDismiss() = runTest {
        val repo = FakeStoriesRepository(storyById = mapOf("404" to AppResult.success(null)))
        val vm = StoryDeepLinkViewModel(repo, TestStoriesDispatchers(UnconfinedTestDispatcher(testScheduler)))

        vm.load("404")

        assertIs<StoryDeepLinkState.NotFound>(vm.state.value)
    }

    @Test
    fun http404ClientErrorTransitionsToNotFound() = runTest {
        val repo = FakeStoriesRepository(
            storyById = mapOf("404" to AppResult.failure(AppError.Network.ClientError(404, "Not found"))),
        )
        val vm = StoryDeepLinkViewModel(repo, TestStoriesDispatchers(UnconfinedTestDispatcher(testScheduler)))

        vm.load("404")

        assertIs<StoryDeepLinkState.NotFound>(vm.state.value)
    }

    @Test
    fun networkErrorTransitionsToRetryableFailedState() = runTest {
        val repo = FakeStoriesRepository(
            storyById = mapOf("99" to AppResult.failure(AppError.Network.NoConnection())),
        )
        val vm = StoryDeepLinkViewModel(repo, TestStoriesDispatchers(UnconfinedTestDispatcher(testScheduler)))

        vm.load("99")

        assertIs<StoryDeepLinkState.Failed>(vm.state.value)
    }
}
