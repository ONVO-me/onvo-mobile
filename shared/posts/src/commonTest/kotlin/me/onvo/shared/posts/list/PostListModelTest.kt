package me.onvo.shared.posts.list

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import me.onvo.core.paging.PageSource
import me.onvo.domain.posts.EngagementKind
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostChange
import me.onvo.shared.posts.PostPlace
import me.onvo.testkit.posts.FakeEngagement
import me.onvo.testkit.posts.FakePosts
import me.onvo.testkit.posts.SamplePosts

@OptIn(ExperimentalCoroutinesApi::class)
class PostListModelTest {
    private val samples = SamplePosts()
    private val posts = FakePosts()
    private val engagement = FakeEngagement()

    private fun rows(vararg ids: Int): List<Post> = ids.map { samples.post(it) }

    private fun TestScope.list(
        place: PostPlace,
        rows: List<Post>,
    ): PostListModel = PostListModel(backgroundScope, place, PageSource.fixed(rows), posts, engagement).also { it.load() }

    private fun run(test: TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher()) { test() }

    private val PostListModel.ids: List<String> get() = state.value.items.map { it.id }

    @Test
    fun `a hidden post comes back where it was`() = run {
        val list = list(PostPlace.Home, rows(1, 2, 3, 4))
        posts.announce(PostChange.Hidden("3"))
        assertEquals(listOf("1", "2", "4"), list.ids)
        posts.announce(PostChange.Removed("1"))
        posts.announce(PostChange.Shown("3"))
        assertEquals(listOf("2", "3", "4"), list.ids, "after the row that stood above it")
    }

    @Test
    fun `undo works for the first row and when the row above is gone too`() = run {
        val list = list(PostPlace.Following, rows(1, 2, 3))
        posts.announce(PostChange.Hidden("1"))
        posts.announce(PostChange.Shown("1"))
        assertEquals(listOf("1", "2", "3"), list.ids)
        posts.announce(PostChange.Hidden("2"))
        posts.announce(PostChange.Removed("1"))
        posts.announce(PostChange.Shown("2"))
        assertEquals(listOf("2", "3"), list.ids)
    }

    @Test
    fun `profile and bookmarks keep a hidden post`() = run {
        val saved = list(PostPlace.Bookmarks, rows(1, 2))
        val profile = list(PostPlace.Profile("p-2"), rows(1, 2))
        posts.announce(PostChange.Hidden("1"))
        assertEquals(listOf("1", "2"), saved.ids)
        assertEquals(listOf("1", "2"), profile.ids)
        assertNull(saved.visits)
        assertNotNull(list(PostPlace.Home, rows(1)).visits)
    }

    @Test
    fun `an own new post goes on top of home and of the own profile only`() = run {
        val home = list(PostPlace.Home, rows(1))
        val mine = list(PostPlace.Profile("p-1"), rows(2))
        val other = list(PostPlace.Profile("p-2"), rows(3))
        val topic = list(PostPlace.Topic, rows(4))
        posts.announce(PostChange.Arrived(samples.post(9, samples.me)))
        assertEquals(listOf("9", "1"), home.ids)
        assertEquals(listOf("9", "2"), mine.ids)
        assertEquals(listOf("3"), other.ids)
        assertEquals(listOf("4"), topic.ids)
        posts.announce(PostChange.Arrived(samples.reply(10, "1", samples.me)))
        assertEquals(listOf("9", "1"), home.ids, "a reply belongs to its thread")
    }

    @Test
    fun `a like shows in every list at once`() = run {
        val first = list(PostPlace.Home, rows(2))
        val second = list(PostPlace.Bookmarks, rows(2))
        val before =
            first.state.value.items
                .single()
        engagement.toggle(EngagementKind.Like, before)
        for (post in listOf(first, second).map {
            it.state.value.items
                .single()
        }) {
            assertEquals(true, post.viewer.liked)
            assertEquals(before.counts.likes + 1, post.counts.likes)
        }
    }
}
