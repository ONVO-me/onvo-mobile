package me.onvo.feature.home

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.paging.Page
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.domain.posts.Category
import me.onvo.feature.home.topic.TopicIntent
import me.onvo.feature.home.topic.TopicViewModel
import me.onvo.testkit.posts.FakeEngagement
import me.onvo.testkit.posts.FakePosts
import me.onvo.testkit.posts.SamplePosts

@OptIn(ExperimentalCoroutinesApi::class)
class TopicViewModelTest {
    private val samples = SamplePosts()
    private val posts = FakePosts()

    @BeforeTest
    fun start() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun end() = Dispatchers.resetMain()

    private fun model(slug: String) = TopicViewModel(slug, posts, FakeEngagement())

    private val TopicViewModel.ids: List<String> get() =
        state.value.posts.items
            .map { it.id }

    @Test
    fun `an address without a topic of ours shows the choice and no posts`() = runTest {
        posts.onCategory = { error("nothing to ask for") }
        val state = model("knitting").state.value
        assertNull(state.topic)
        assertTrue(state.topics.isNotEmpty())
        assertTrue(state.posts.isEmpty)
    }

    @Test
    fun `a topic that is not offered comes first`() = runTest {
        val other = Category.entries.firstOrNull { it !in Category.featured } ?: return@runTest
        assertEquals(
            other,
            model(other.slug)
                .state.value.topics
                .first(),
        )
    }

    @Test
    fun `the posts of the last tap win and the old ones stay meanwhile`() = runTest {
        val slow = CompletableDeferred<Unit>()
        posts.onCategory = { topic ->
            PageSource {
                if (topic == Category.Food) slow.await()
                AppResult.success(Page(listOf(samples.post(topic.ordinal + 1))))
            }
        }
        val model = model(Category.Gaming.slug)
        val first = model.ids
        model.onIntent(TopicIntent.Choose(Category.Food))
        assertEquals(first, model.ids)
        assertTrue(model.state.value.isChanging)
        model.onIntent(TopicIntent.Choose(Category.Science))
        slow.complete(Unit)
        assertEquals(listOf("${Category.Science.ordinal + 1}"), model.ids)
        assertTrue(!model.state.value.isChanging)
    }
}
