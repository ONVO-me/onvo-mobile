package me.onvo.feature.home

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TestTimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.core.paging.Page
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowState
import me.onvo.domain.posts.Post
import me.onvo.feature.home.feed.HomeEffect
import me.onvo.feature.home.feed.HomeIntent
import me.onvo.feature.home.feed.HomeViewModel
import me.onvo.navigation.AppLink.HomeFeed
import me.onvo.testkit.people.FakeFollows
import me.onvo.testkit.people.FakePeople
import me.onvo.testkit.people.FakeSession
import me.onvo.testkit.posts.FakeEngagement
import me.onvo.testkit.posts.FakePosts
import me.onvo.testkit.posts.SamplePosts

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private val samples = SamplePosts()
    private val posts = FakePosts()
    private val engagement = FakeEngagement()
    private val follows = FakeFollows()
    private val time = TestTimeSource()

    @BeforeTest
    fun start() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun end() = Dispatchers.resetMain()

    private fun model(me: Author? = samples.me) = HomeViewModel(posts, engagement, FakePeople(), follows, FakeSession(me), time)

    private fun rows(vararg ids: Int): List<Post> = ids.map { samples.post(it) }

    private fun TestScope.effects(model: HomeViewModel): List<HomeEffect> = mutableListOf<HomeEffect>().also { seen ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.effects.toList(seen) }
    }

    private val HomeViewModel.ids: List<String> get() =
        state.value.forYou.items
            .map { it.id }

    @Test
    fun `a guest sees the newest posts and nothing else is asked for`() = runTest {
        posts.onLatest = { PageSource.fixed(rows(5)) }
        posts.onHome = { PageSource { error("not for guests") } }
        val model = model(me = null)
        model.onIntent(HomeIntent.Show(HomeFeed.ForYou))
        assertEquals(
            listOf("5"),
            model.state.value.latest.items
                .map { it.id },
        )
        assertTrue(!model.state.value.isMember)
    }

    @Test
    fun `a refresh replaces the ranking and a failed one leaves it`() = runTest {
        var answers: AppResult<Page<Post>, AppError> = AppResult.success(Page(rows(1, 2)))
        posts.onHome = { PageSource { answers } }
        val model = model()
        val effects = effects(model)
        model.onIntent(HomeIntent.Show(HomeFeed.ForYou))
        answers = AppResult.success(Page(rows(3)))
        model.onIntent(HomeIntent.Refresh(HomeFeed.ForYou))
        assertEquals(listOf("3"), model.ids, "rows of the old ranking are gone")
        answers = AppResult.failure(AppError.Network.NoConnection())
        model.onIntent(HomeIntent.Refresh(HomeFeed.ForYou))
        assertEquals(listOf("3"), model.ids)
        assertTrue(effects.single() is HomeEffect.RefreshFailed)
        assertTrue(
            model.state.value.renewing
                .isEmpty(),
        )
    }

    @Test
    fun `several wishes at once share one new ranking`() = runTest {
        var asked = 0
        val gate = CompletableDeferred<Unit>()
        posts.onHome = {
            PageSource {
                asked++
                if (asked > 1) gate.await()
                AppResult.success(Page(rows(asked)))
            }
        }
        val model = model()
        model.onIntent(HomeIntent.Show(HomeFeed.ForYou))
        repeat(3) { model.onIntent(HomeIntent.Refresh(HomeFeed.ForYou)) }
        assertTrue(HomeFeed.ForYou in model.state.value.renewing)
        gate.complete(Unit)
        assertEquals(2, asked)
        assertEquals(listOf("2"), model.ids)
    }

    @Test
    fun `newer posts wait for somebody who reads further down`() = runTest {
        var asked = 0
        posts.onHome = { PageSource { AppResult.success(Page(if (asked++ == 0) rows(1, 2) else rows(7, 1, 2))) } }
        val model = model()
        val effects = effects(model)
        model.onIntent(HomeIntent.Show(HomeFeed.ForYou))
        model.onIntent(HomeIntent.AtTop(HomeFeed.ForYou, false))
        model.onIntent(HomeIntent.AppLeft())
        time += 6.minutes
        model.onIntent(HomeIntent.AppCameBack)
        assertEquals(listOf("1", "2"), model.ids, "nothing moves under the reader")
        assertTrue(HomeFeed.ForYou in model.state.value.newPosts)
        model.onIntent(HomeIntent.ShowNewPosts(HomeFeed.ForYou))
        assertEquals(listOf("7", "1", "2"), model.ids)
        assertEquals(2, asked, "the page that waited is used")
        assertTrue(
            model.state.value.newPosts
                .isEmpty(),
        )
        assertEquals(HomeEffect.ScrollToTop(HomeFeed.ForYou), effects.single())
    }

    @Test
    fun `a short absence changes nothing and a long one at the top refreshes`() = runTest {
        var asked = 0
        posts.onHome = { PageSource { AppResult.success(Page(rows(++asked))) } }
        val model = model()
        model.onIntent(HomeIntent.Show(HomeFeed.ForYou))
        model.onIntent(HomeIntent.AppLeft())
        time += 4.minutes
        model.onIntent(HomeIntent.AppCameBack)
        assertEquals(1, asked)
        model.onIntent(HomeIntent.AppLeft())
        time += 5.minutes
        model.onIntent(HomeIntent.AppCameBack)
        assertEquals(listOf("2"), model.ids)
        assertTrue("flush" in engagement.reports)
    }

    @Test
    fun `an unfollow empties the pages of following when it is seen next`() = runTest {
        var asked = 0
        posts.onFollowing = { PageSource { AppResult.success(Page(rows(if (asked++ == 0) 1 else 2))) } }
        val model = model()
        model.onIntent(HomeIntent.Show(HomeFeed.Following))
        model.onIntent(HomeIntent.Show(HomeFeed.ForYou))
        follows.relationships.update { it.copy(follows = it.follows.put("p-2", FollowState.None)) }
        assertEquals(1, asked, "nobody is looking")
        model.onIntent(HomeIntent.Show(HomeFeed.Following))
        assertEquals(
            listOf("2"),
            model.state.value.following.items
                .map { it.id },
        )
    }
}
