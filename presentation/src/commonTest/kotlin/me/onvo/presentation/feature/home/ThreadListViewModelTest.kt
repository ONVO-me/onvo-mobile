package me.onvo.presentation.feature.home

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
class ThreadListViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()
    private val dispatchers = object : DispatcherProvider {
        override val main = testDispatcher
        override val io = testDispatcher
        override val default = testDispatcher
        override val unconfined = testDispatcher
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(testDispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun createSut(repo: FakeThreadListFeedRepository): ThreadListViewModel {
        val store = PostInteractionStore(repo, dispatchers)
        return ThreadListViewModel(repo, store, dispatchers)
    }

    @Test
    fun bookmarks_load_and_paginate_with_retryable_errors() {
        val repo = FakeThreadListFeedRepository()
        val cursor1 = PageCursor.IdRange(lastId = "b1")
        repo.bookmarkPages += AppResult.Success(PagedResult(persistentListOf(tlPost("b1")), cursor1, hasMore = true))
        repo.bookmarkPages += AppResult.Failure(AppError.Network.NoConnection())
        repo.bookmarkPages += AppResult.Success(PagedResult(persistentListOf(tlPost("b2")), null, hasMore = false))
        val sut = createSut(repo)

        sut.onIntent(ThreadListContract.Intent.Load(ThreadListSource.Bookmarks))
        assertEquals(listOf("b1"), sut.state.value.posts.map { it.id })
        assertTrue(sut.state.value.hasMore)

        sut.onIntent(ThreadListContract.Intent.LoadMore)
        assertTrue(sut.state.value.hasMore, "load-more error must remain retryable")
        assertNotNull(sut.state.value.loadMoreError)

        sut.onIntent(ThreadListContract.Intent.RetryLoadMore)
        assertNull(sut.state.value.loadMoreError)
        assertEquals(listOf("b1", "b2"), sut.state.value.posts.map { it.id })
        assertFalse(sut.state.value.hasMore)
    }

    @Test
    fun category_source_resolves_slug_and_loads_feed() {
        val repo = FakeThreadListFeedRepository()
        repo.categoryPages += AppResult.Success(PagedResult(persistentListOf(tlPost("c1")), null, hasMore = false))
        val sut = createSut(repo)

        sut.onIntent(ThreadListContract.Intent.Load(ThreadListSource.Category("technology")))
        assertEquals(listOf(PostCategory.Technology), repo.requestedCategories)
        assertEquals(listOf("c1"), sut.state.value.posts.map { it.id })
    }

    @Test
    fun unknown_category_slug_surfaces_error() {
        val repo = FakeThreadListFeedRepository()
        val sut = createSut(repo)

        sut.onIntent(ThreadListContract.Intent.Load(ThreadListSource.Category("does_not_exist")))
        assertNotNull(sut.state.value.error)
        assertTrue(sut.state.value.posts.isEmpty())
    }

    @Test
    fun failed_refresh_keeps_existing_posts_and_emits_error() = runTest {
        val repo = FakeThreadListFeedRepository()
        repo.bookmarkPages += AppResult.Success(PagedResult(persistentListOf(tlPost("b1")), null, hasMore = false))
        repo.bookmarkPages += AppResult.Failure(AppError.Network.NoConnection())
        val sut = createSut(repo)

        sut.onIntent(ThreadListContract.Intent.Load(ThreadListSource.Bookmarks))
        sut.effect.test {
            sut.onIntent(ThreadListContract.Intent.Refresh)
            assertEquals(ThreadListContract.Effect.ShowError(UiText.Resource("toast.networkError")), awaitItem())
        }
        assertEquals(listOf("b1"), sut.state.value.posts.map { it.id })
        assertNull(sut.state.value.error)
    }

    @Test
    fun optimistic_like_repost_and_rollback() {
        val repo = FakeThreadListFeedRepository()
        repo.repostResult = AppResult.Failure(AppError.Network.NoConnection())
        repo.bookmarkPages += AppResult.Success(PagedResult(persistentListOf(tlPost("b1")), null, hasMore = false))
        val sut = createSut(repo)

        sut.onIntent(ThreadListContract.Intent.Load(ThreadListSource.Bookmarks))
        sut.onIntent(ThreadListContract.Intent.LikeToggled("b1"))
        assertTrue(sut.state.value.posts.single().viewerActions.liked)
        assertEquals(1, sut.state.value.posts.single().engagement.likeCount)

        sut.onIntent(ThreadListContract.Intent.RepostToggled("b1"))
        assertFalse(sut.state.value.posts.single().viewerActions.reposted)
        assertEquals(0, sut.state.value.posts.single().engagement.repostCount)
    }
}

private fun tlPost(id: String): Post = Post(
    id = id,
    authorId = "author-$id",
    authorUsername = "user$id",
    authorFullname = "User $id",
    authorAvatarUrl = null,
    authorIsVerified = false,
    createdAt = Instant.fromEpochMilliseconds(0),
    content = PostContent.Text("body $id"),
    replyToId = null,
    originalPostId = null,
    engagement = PostEngagement(0, 0, 0, 0, 0),
    viewerActions = ViewerActions(liked = false, bookmarked = false, reposted = false, muted = false),
    threadId = "thread-$id",
)

private class FakeThreadListFeedRepository : FeedRepository {
    val bookmarkPages = ArrayDeque<AppResult<PagedResult<Post>, AppError>>()
    val categoryPages = ArrayDeque<AppResult<PagedResult<Post>, AppError>>()
    val requestedCategories = mutableListOf<PostCategory>()
    var repostResult: EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun fetchBookmarks(cursor: PageCursor): AppResult<PagedResult<Post>, AppError> =
        bookmarkPages.removeFirstOrNull() ?: AppResult.Success(PagedResult.empty())

    override suspend fun fetchCategoryFeed(
        category: PostCategory,
        cursor: PageCursor,
    ): AppResult<PagedResult<Post>, AppError> {
        requestedCategories += category
        return categoryPages.removeFirstOrNull() ?: AppResult.Success(PagedResult.empty())
    }

    override suspend fun like(id: String): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun unlike(id: String): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun bookmark(id: String): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun unbookmark(id: String): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun repost(id: String): EmptyResult<AppError> = repostResult

    override suspend fun unrepost(id: String): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun fetchTimeline(cursor: PageCursor) = error("unused")

    override suspend fun fetchUserPosts(userId: String, cursor: PageCursor) = error("unused")

    override suspend fun fetchUserReposts(userId: String, cursor: PageCursor) = error("unused")

    override suspend fun fetchUserLikes(userId: String, cursor: PageCursor) = error("unused")

    override suspend fun fetchPost(id: String, threadId: String?) = error("unused")

    override suspend fun fetchThread(rootId: String, threadId: String?): AppResult<PostThread, AppError> = error("unused")

    override suspend fun createPost(content: PostContent, anonymous: Boolean) = error("unused")

    override suspend fun deletePost(id: String) = error("unused")

    override suspend fun undoDelete(id: String) = error("unused")

    override suspend fun fetchPostLikers(postId: String, cursor: PageCursor) = error("unused")

    override suspend fun fetchReposters(messageId: String, cursor: PageCursor) = error("unused")
}
