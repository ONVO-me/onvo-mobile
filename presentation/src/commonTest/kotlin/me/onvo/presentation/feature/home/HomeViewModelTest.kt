package me.onvo.presentation.feature.home

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.ui.UiText
import me.onvo.domain.common.PageCursor
import me.onvo.domain.common.PagedResult
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostCategory
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.feed.PostEngagement
import me.onvo.domain.feature.feed.PostInteractionStore
import me.onvo.domain.feature.feed.PostThread
import me.onvo.domain.feature.feed.ViewerActions
import me.onvo.domain.repository.FeedRepository

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(testDispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun store(repo: FakeFeedRepository) = PostInteractionStore(repo, TestDispatchers(testDispatcher))

    private fun vm(
        repo: FakeFeedRepository,
        interactions: PostInteractionStore = store(repo),
        exploreFetcher: (suspend (PageCursor) -> AppResult<PagedResult<Post>, AppError>)? = null,
        seenFlusher: (suspend (List<String>) -> Unit)? = null,
    ) = HomeViewModel(
        savedStateHandle = SavedStateHandle(),
        feedRepository = repo,
        interactions = interactions,
        dispatchers = TestDispatchers(testDispatcher),
        exploreFetcher = exploreFetcher,
        seenFlusher = seenFlusher,
    )

    @Test
    fun initial_load_populates_posts() {
        val repo = FakeFeedRepository()
        repo.timelinePages += AppResult.Success(PagedResult(persistentListOf(post("1"), post("2")), null, hasMore = false))
        val sut = vm(repo)
        val s = sut.state.value
        assertFalse(s.isLoading)
        assertTrue(s.hasLoadedOnce)
        assertEquals(listOf("1", "2"), s.posts.map { it.id })
    }

    @Test
    fun empty_home_feed_falls_back_to_explore() {
        val repo = FakeFeedRepository()
        repo.timelinePages += AppResult.Success(PagedResult.empty())
        val explorePages = ArrayDeque<AppResult<PagedResult<Post>, AppError>>()
        explorePages += AppResult.Success(
            PagedResult(persistentListOf(post("e1"), post("e2")), PageCursor.IdRange(lastId = "e2"), hasMore = true),
        )
        val sut = vm(repo, exploreFetcher = { explorePages.removeFirstOrNull() ?: AppResult.Success(PagedResult.empty()) })

        val s = sut.state.value
        assertTrue(s.usingExplore)
        assertTrue(s.hasMore)
        assertEquals(listOf("e1", "e2"), s.posts.map { it.id })
    }

    @Test
    fun exhausted_home_feed_transitions_to_explore_on_load_more() {
        val repo = FakeFeedRepository()
        repo.timelinePages += AppResult.Success(
            PagedResult(persistentListOf(post("h1")), null, hasMore = false),
        )
        val explorePages = ArrayDeque<AppResult<PagedResult<Post>, AppError>>()
        explorePages += AppResult.Success(
            PagedResult(persistentListOf(post("h1"), post("e1")), PageCursor.IdRange(lastId = "e1"), hasMore = true),
        )
        explorePages += AppResult.Success(
            PagedResult(persistentListOf(post("e2")), null, hasMore = false),
        )
        val sut = vm(repo, exploreFetcher = { explorePages.removeFirstOrNull() ?: AppResult.Success(PagedResult.empty()) })

        assertFalse(sut.state.value.usingExplore)
        assertTrue(sut.state.value.hasMore, "single-page home keeps paging enabled to fall into explore")

        sut.onIntent(HomeContract.Intent.LoadMore)
        assertTrue(sut.state.value.usingExplore)
        assertEquals(listOf("h1", "e1"), sut.state.value.posts.map { it.id })
        assertTrue(sut.state.value.hasMore)

        sut.onIntent(HomeContract.Intent.LoadMore)
        assertEquals(listOf("h1", "e1", "e2"), sut.state.value.posts.map { it.id })
        assertFalse(sut.state.value.hasMore)
    }

    @Test
    fun pagination_error_stays_retryable_and_resumes_from_same_cursor() {
        val repo = FakeFeedRepository()
        val cursor1 = PageCursor.IdRange(lastId = "1")
        repo.timelinePages += AppResult.Success(PagedResult(persistentListOf(post("1")), cursor1, hasMore = true))
        repo.timelinePages += AppResult.Failure(AppError.Network.NoConnection())
        repo.timelinePages += AppResult.Success(PagedResult(persistentListOf(post("2")), null, hasMore = false))
        val sut = vm(repo)

        sut.onIntent(HomeContract.Intent.LoadMore)

        val afterFail = sut.state.value
        assertTrue(afterFail.hasMore, "transient pagination failure must NOT disable hasMore (iOS bug #22)")
        assertNotNull(afterFail.loadMoreError)
        assertFalse(afterFail.isLoadingMore)
        assertEquals(listOf("1"), afterFail.posts.map { it.id })

        // Automatic LoadMore while error is shown should not spam retries.
        sut.onIntent(HomeContract.Intent.LoadMore)
        assertEquals(listOf("1"), sut.state.value.posts.map { it.id })

        // Explicit retry resumes from the exact same cursor and succeeds.
        sut.onIntent(HomeContract.Intent.RetryLoadMore)
        val afterRetry = sut.state.value
        assertNull(afterRetry.loadMoreError)
        assertEquals(listOf("1", "2"), afterRetry.posts.map { it.id })
        assertEquals(listOf(PageCursor.FirstPage, cursor1, cursor1), repo.timelineCursors)
    }

    @Test
    fun seen_batching_flushes_at_8_on_dispose_and_resets_on_refresh() {
        val repo = FakeFeedRepository()
        repo.timelinePages += AppResult.Success(PagedResult(persistentListOf(post("1")), null, hasMore = false))
        repo.timelinePages += AppResult.Success(PagedResult(persistentListOf(post("1")), null, hasMore = false))
        val batches = mutableListOf<List<String>>()
        val sut = vm(repo, seenFlusher = { batches += it })

        // 7 cards should stay buffered (threshold is 8).
        for (i in 1..7) {
            sut.onIntent(HomeContract.Intent.CardAppeared("$i"))
        }
        assertTrue(batches.isEmpty())

        // Duplicate IDs do not count toward threshold.
        sut.onIntent(HomeContract.Intent.CardAppeared("1"))
        assertTrue(batches.isEmpty())

        // 8th unique card triggers auto-flush.
        sut.onIntent(HomeContract.Intent.CardAppeared("8"))
        assertEquals(1, batches.size)
        assertEquals((1..8).map { "$it" }, batches[0])

        // Already-flushed IDs are ignored before refresh.
        sut.onIntent(HomeContract.Intent.CardAppeared("1"))
        sut.onIntent(HomeContract.Intent.FlushSeen)
        assertEquals(1, batches.size)

        // New card flushed explicitly on screen leave / dispose.
        sut.onIntent(HomeContract.Intent.CardAppeared("9"))
        sut.onIntent(HomeContract.Intent.FlushSeen)
        assertEquals(2, batches.size)
        assertEquals(listOf("9"), batches[1])

        // Refresh resets flushedSeen so previously seen IDs are tracked again (iOS bug #22).
        sut.onIntent(HomeContract.Intent.Refresh)
        sut.onIntent(HomeContract.Intent.CardAppeared("1"))
        sut.onIntent(HomeContract.Intent.FlushSeen)
        assertEquals(3, batches.size)
        assertEquals(listOf("1"), batches[2])
    }

    @Test
    fun initial_failure_preserves_server_error_message() {
        val repo = FakeFeedRepository()
        repo.timelinePages += AppResult.Failure(AppError.Network.ClientError(503, "Feed temporarily unavailable"))
        val sut = vm(repo)

        assertEquals(UiText.DynamicString("Feed temporarily unavailable"), sut.state.value.error)
    }

    @Test
    fun failed_refresh_keeps_existing_posts_and_emits_error_effect() = runTest {
        val repo = FakeFeedRepository()
        repo.timelinePages += AppResult.Success(PagedResult(persistentListOf(post("1")), null, hasMore = false))
        repo.timelinePages += AppResult.Failure(AppError.Network.NoConnection())
        val sut = vm(repo)

        sut.effect.test {
            sut.onIntent(HomeContract.Intent.Refresh)
            assertEquals(HomeContract.Effect.ShowError(UiText.Resource("toast.networkError")), awaitItem())
        }
        assertEquals(listOf("1"), sut.state.value.posts.map { it.id })
        assertNull(sut.state.value.error)
        assertFalse(sut.state.value.isRefreshing)
    }

    @Test
    fun toggle_like_applies_optimistically_and_persists() {
        val repo = FakeFeedRepository()
        repo.timelinePages +=
            AppResult.Success(
                PagedResult(persistentListOf(post("1", liked = false, likeCount = 5)), null, hasMore = false),
            )
        val sut = vm(repo)

        sut.onIntent(HomeContract.Intent.LikeToggled("1"))

        val post = sut.state.value.posts.first { it.id == "1" }
        assertTrue(post.viewerActions.liked, "heart should fill optimistically")
        assertEquals(6, post.engagement.likeCount, "like count should bump by 1")
        assertEquals(listOf("1"), repo.likeCalls, "repository.like should be invoked once")
    }

    @Test
    fun toggle_like_rolls_back_on_failure() {
        val repo = FakeFeedRepository()
        repo.likeResult = AppResult.Failure(AppError.Network.NoConnection())
        repo.timelinePages +=
            AppResult.Success(
                PagedResult(persistentListOf(post("1", liked = false, likeCount = 5)), null, hasMore = false),
            )
        val sut = vm(repo)

        sut.onIntent(HomeContract.Intent.LikeToggled("1"))

        val post = sut.state.value.posts.first { it.id == "1" }
        assertFalse(post.viewerActions.liked, "like should roll back after a failed request")
        assertEquals(5, post.engagement.likeCount, "like count should return to its original value")
    }

    @Test
    fun toggle_bookmark_applies_optimistically() {
        val repo = FakeFeedRepository()
        repo.timelinePages +=
            AppResult.Success(
                PagedResult(persistentListOf(post("1", bookmarked = false, bookmarkCount = 2)), null, hasMore = false),
            )
        val sut = vm(repo)

        sut.onIntent(HomeContract.Intent.BookmarkToggled("1"))

        val post = sut.state.value.posts.first { it.id == "1" }
        assertTrue(post.viewerActions.bookmarked)
        assertEquals(3, post.engagement.bookmarkCount)
        assertEquals(listOf("1"), repo.bookmarkCalls)
    }

    @Test
    fun post_deleted_updated_and_reply_added_mutate_feed_in_place() {
        val repo = FakeFeedRepository()
        val p1 = post("1").copy(threadId = "t1")
        val p2 = post("2").copy(threadId = "t2")
        repo.timelinePages += AppResult.Success(PagedResult(persistentListOf(p1, p2), null, hasMore = false))
        val sut = vm(repo)

        sut.onIntent(HomeContract.Intent.ReplyAdded("t1"))
        assertEquals(1, sut.state.value.posts.first { it.id == "1" }.engagement.replyCount)

        val edited = p1.copy(content = PostContent.Text("edited body"))
        sut.onIntent(HomeContract.Intent.PostUpdated(edited))
        assertEquals(PostContent.Text("edited body"), sut.state.value.posts.first { it.id == "1" }.content)

        sut.onIntent(HomeContract.Intent.PostDeleted("2"))
        assertEquals(listOf("1"), sut.state.value.posts.map { it.id })
    }

    @Test
    fun load_more_appends_and_dedupes_by_id() {
        val repo = FakeFeedRepository()
        repo.timelinePages +=
            AppResult.Success(
                PagedResult(persistentListOf(post("1"), post("2")), PageCursor.IdRange(lastId = "2"), hasMore = true),
            )
        repo.timelinePages +=
            AppResult.Success(
                PagedResult(persistentListOf(post("2"), post("3")), null, hasMore = false),
            )
        val sut = vm(repo)

        sut.onIntent(HomeContract.Intent.LoadMore)

        val s = sut.state.value
        assertEquals(listOf("1", "2", "3"), s.posts.map { it.id }, "second page appended, duplicate id removed")
        assertFalse(s.hasMore)
        assertFalse(s.isLoadingMore, "append flag should clear after the page resolves")
    }

    @Test
    fun load_more_stops_when_a_page_yields_no_new_items() {
        val repo = FakeFeedRepository()
        repo.timelinePages +=
            AppResult.Success(PagedResult(persistentListOf(post("1")), PageCursor.IdRange(lastId = "1"), hasMore = true))
        repo.timelinePages +=
            AppResult.Success(PagedResult(persistentListOf(post("1")), PageCursor.IdRange(lastId = "1"), hasMore = true))
        val sut = vm(repo)

        sut.onIntent(HomeContract.Intent.LoadMore)

        val s = sut.state.value
        assertEquals(listOf("1"), s.posts.map { it.id }, "no new items merged in")
        assertFalse(s.hasMore, "grew-guard must flip hasMore off so the loop terminates")
    }

    @Test
    fun like_on_one_screen_syncs_to_another_through_the_shared_store() {
        val repo = FakeFeedRepository()
        repo.timelinePages +=
            AppResult.Success(
                PagedResult(persistentListOf(post("1", liked = false, likeCount = 5)), null, hasMore = false),
            )
        repo.timelinePages +=
            AppResult.Success(
                PagedResult(persistentListOf(post("1", liked = false, likeCount = 5)), null, hasMore = false),
            )
        val shared = store(repo)
        val screenA = vm(repo, shared)
        val screenB = vm(repo, shared)

        screenA.onIntent(HomeContract.Intent.LikeToggled("1"))

        val onB = screenB.state.value.posts.first { it.id == "1" }
        assertTrue(onB.viewerActions.liked, "a like on screen A must propagate to screen B via the shared store")
        assertEquals(6, onB.engagement.likeCount, "the synced like count must match")
    }

    @Test
    fun post_click_emits_navigate_effect() = runTest {
        val repo = FakeFeedRepository()
        repo.timelinePages += AppResult.Success(PagedResult(persistentListOf(post("9")), null, hasMore = false))
        val sut = vm(repo)

        sut.effect.test {
            sut.onIntent(HomeContract.Intent.PostClicked("9"))
            assertEquals(HomeContract.Effect.NavigateToPostDetails("9"), awaitItem())
        }
    }
}

// ---- Test doubles ---------------------------------------------------------

@OptIn(ExperimentalCoroutinesApi::class)
private class TestDispatchers(
    private val d: kotlinx.coroutines.CoroutineDispatcher,
) : DispatcherProvider {
    override val main = d
    override val io = d
    override val default = d
    override val unconfined = d
}

private fun post(
    id: String,
    liked: Boolean = false,
    likeCount: Int = 0,
    bookmarked: Boolean = false,
    bookmarkCount: Int = 0,
): Post = Post(
    id = id,
    authorId = "author-$id",
    authorUsername = "user$id",
    authorFullname = null,
    authorAvatarUrl = null,
    authorIsVerified = false,
    createdAt = Instant.fromEpochMilliseconds(0),
    content = PostContent.Text("post $id"),
    replyToId = null,
    originalPostId = null,
    engagement = PostEngagement(likeCount, 0, 0, bookmarkCount, 0),
    viewerActions = ViewerActions(liked = liked, bookmarked = bookmarked, reposted = false, muted = false),
)

private class FakeFeedRepository : FeedRepository {
    val timelinePages = ArrayDeque<AppResult<PagedResult<Post>, AppError>>()
    val timelineCursors = mutableListOf<PageCursor>()
    var likeResult: EmptyResult<AppError> = AppResult.Success(Unit)
    var bookmarkResult: EmptyResult<AppError> = AppResult.Success(Unit)
    val likeCalls = mutableListOf<String>()
    val unlikeCalls = mutableListOf<String>()
    val bookmarkCalls = mutableListOf<String>()
    val unbookmarkCalls = mutableListOf<String>()

    override suspend fun fetchTimeline(cursor: PageCursor): AppResult<PagedResult<Post>, AppError> {
        timelineCursors += cursor
        return timelinePages.removeFirstOrNull() ?: AppResult.Success(PagedResult.empty())
    }

    override suspend fun like(id: String): EmptyResult<AppError> = likeResult.also { likeCalls += id }

    override suspend fun unlike(id: String): EmptyResult<AppError> = AppResult.Success(Unit).also { unlikeCalls += id }

    override suspend fun bookmark(id: String): EmptyResult<AppError> = bookmarkResult.also { bookmarkCalls += id }

    override suspend fun unbookmark(id: String): EmptyResult<AppError> = AppResult.Success(Unit).also { unbookmarkCalls += id }

    override suspend fun fetchCategoryFeed(
        category: PostCategory,
        cursor: PageCursor,
    ) = unused()

    override suspend fun fetchUserPosts(
        userId: String,
        cursor: PageCursor,
    ) = unused()

    override suspend fun fetchUserReposts(
        userId: String,
        cursor: PageCursor,
    ) = unused()

    override suspend fun fetchUserLikes(
        userId: String,
        cursor: PageCursor,
    ) = unused()

    override suspend fun fetchPost(
        id: String,
        threadId: String?,
    ) = error("unused")

    override suspend fun fetchThread(
        rootId: String,
        threadId: String?,
    ): AppResult<PostThread, AppError> = error("unused")

    override suspend fun createPost(
        content: PostContent,
        anonymous: Boolean,
    ) = error("unused")

    override suspend fun deletePost(id: String): EmptyResult<AppError> = error("unused")

    override suspend fun undoDelete(id: String): EmptyResult<AppError> = error("unused")

    override suspend fun repost(id: String): EmptyResult<AppError> = error("unused")

    override suspend fun unrepost(id: String): EmptyResult<AppError> = error("unused")

    override suspend fun fetchBookmarks(cursor: PageCursor) = unused()

    override suspend fun fetchPostLikers(
        postId: String,
        cursor: PageCursor,
    ) = error("unused")

    override suspend fun fetchReposters(
        messageId: String,
        cursor: PageCursor,
    ) = error("unused")

    private fun unused(): AppResult<PagedResult<Post>, AppError> = error("unused")
}
