package me.onvo.presentation.feature.compose

import androidx.lifecycle.viewModelScope
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.common.PageCursor
import me.onvo.domain.common.PagedResult
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostCategory
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.feed.PostEngagement
import me.onvo.domain.feature.feed.PostInteractionStore
import me.onvo.domain.feature.feed.PostThread
import me.onvo.domain.feature.feed.PostVisibility
import me.onvo.domain.feature.feed.ViewerActions
import me.onvo.domain.feature.media.UploadPurpose
import me.onvo.domain.feature.media.UploadedMedia
import me.onvo.domain.feature.profile.User
import me.onvo.domain.repository.CatalogItem
import me.onvo.domain.repository.CatalogKind
import me.onvo.domain.repository.FeedRepository
import me.onvo.domain.repository.MediaRepository

@OptIn(ExperimentalCoroutinesApi::class)
class ComposeViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val dispatchers = object : DispatcherProvider {
        override val main = dispatcher
        override val io = dispatcher
        override val default = dispatcher
        override val unconfined = dispatcher
    }
    private val scopes = mutableListOf<CoroutineScope>()

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun teardown() {
        scopes.forEach { it.cancel() }
        scopes.clear()
        Dispatchers.resetMain()
    }

    private fun createVm(
        feed: FakeComposeFeedRepository = FakeComposeFeedRepository(),
        media: FakeComposeMediaRepository = FakeComposeMediaRepository(),
        store: PostInteractionStore = PostInteractionStore(feed, dispatchers),
    ): ComposeViewModel = ComposeViewModel(feed, media, store, dispatchers).also { scopes += it.viewModelScope }

    @Test
    fun composerLimits_counterAndOverLimitThresholds() {
        assertFalse(ComposerLimits.shouldShowCounter(0, ComposerLimits.POST_MAX))
        assertFalse(ComposerLimits.shouldShowCounter(4499, ComposerLimits.POST_MAX))
        assertTrue(ComposerLimits.shouldShowCounter(4500, ComposerLimits.POST_MAX))
        assertTrue(ComposerLimits.shouldShowCounter(5001, ComposerLimits.POST_MAX))

        assertFalse(ComposerLimits.shouldShowCounter(239, ComposerLimits.STORY_CAPTION_MAX))
        assertTrue(ComposerLimits.shouldShowCounter(240, ComposerLimits.STORY_CAPTION_MAX))

        assertFalse(ComposerLimits.isOverLimit("a".repeat(5000), ComposerLimits.POST_MAX))
        assertTrue(ComposerLimits.isOverLimit("a".repeat(5001), ComposerLimits.POST_MAX))
        assertEquals(-1, ComposerLimits.remaining("a".repeat(5001), ComposerLimits.POST_MAX))
    }

    @Test
    fun compose_imageAndCatalogAreMutuallyExclusive() {
        val vm = createVm()
        val sampleCatalog = CatalogItem(
            id = "550",
            title = "Fight Club",
            subtitle = "1999",
            artworkUrl = null,
            kind = CatalogKind.Movie,
            url = null,
        )
        val sampleBytes = byteArrayOf(1, 2, 3)

        vm.onIntent(ComposeContract.Intent.ImageSelected(sampleBytes))
        assertContentEquals(sampleBytes, vm.state.value.imageBytes)
        assertNull(vm.state.value.catalog)
        assertTrue(vm.state.value.canPost)

        vm.onIntent(ComposeContract.Intent.CatalogSelected(sampleCatalog))
        assertEquals(sampleCatalog, vm.state.value.catalog)
        assertNull(vm.state.value.imageBytes)
        assertTrue(vm.state.value.canPost)

        vm.onIntent(ComposeContract.Intent.ImageSelected(sampleBytes))
        assertContentEquals(sampleBytes, vm.state.value.imageBytes)
        assertNull(vm.state.value.catalog)
    }

    @Test
    fun compose_blocksSendOverCharLimitAndShowsCounter() {
        val feed = FakeComposeFeedRepository()
        val vm = createVm(feed = feed)
        val overText = "x".repeat(ComposerLimits.POST_MAX + 1)

        vm.onIntent(ComposeContract.Intent.BodyChanged(overText))
        assertTrue(vm.state.value.isOverLimit)
        assertTrue(vm.state.value.showCharCounter)
        assertEquals(-1, vm.state.value.remainingChars)
        assertFalse(vm.state.value.canPost)

        vm.onIntent(ComposeContract.Intent.Submit)
        assertEquals(0, feed.createCalls)
    }

    @Test
    fun compose_publishesWithVisibilityCategoryAndCatalog() = runTest {
        val feed = FakeComposeFeedRepository()
        val store = PostInteractionStore(feed, dispatchers)
        val vm = createVm(feed = feed, store = store)
        val catalog = CatalogItem("track-1", "Midnight", "Artist", null, CatalogKind.Song, null)

        val effect = async { vm.effect.first() }
        vm.onIntent(ComposeContract.Intent.BodyChanged("Great track"))
        vm.onIntent(ComposeContract.Intent.VisibilityChanged(PostVisibility.Followers))
        vm.onIntent(ComposeContract.Intent.CategoryChanged(PostCategory.Entertainment))
        vm.onIntent(ComposeContract.Intent.CatalogSelected(catalog))
        vm.onIntent(ComposeContract.Intent.Submit)

        val posted = assertIs<ComposeContract.Effect.Posted>(effect.await())
        assertEquals("created", posted.post.id)
        assertEquals(PostVisibility.Followers, feed.lastVisibility)
        assertEquals(PostCategory.Entertainment, feed.lastCategory)
        assertEquals(catalog, feed.lastCatalog)
        assertEquals("", vm.state.value.body)
        assertNull(vm.state.value.catalog)
        assertNotNull(store.posts.value["created"])
    }

    @Test
    fun compose_failedPublishRetainsDraftAndReusesUploadOnRetry() = runTest {
        val feed = FakeComposeFeedRepository().apply {
            gate = CompletableDeferred()
            failCreate = true
        }
        val media = FakeComposeMediaRepository()
        val vm = createVm(feed = feed, media = media)
        val bytes = byteArrayOf(7, 8, 9)

        vm.onIntent(ComposeContract.Intent.BodyChanged("Draft text"))
        vm.onIntent(ComposeContract.Intent.ImageSelected(bytes))
        vm.onIntent(ComposeContract.Intent.Submit)
        vm.onIntent(ComposeContract.Intent.Submit)

        assertEquals(1, media.uploadCalls)
        assertEquals(1, feed.createCalls)
        assertTrue(vm.state.value.isPosting)

        val err = async { vm.effect.first() }
        feed.gate!!.complete(Unit)
        assertIs<ComposeContract.Effect.Error>(err.await())
        assertFalse(vm.state.value.isPosting)
        assertEquals("Draft text", vm.state.value.body)
        assertContentEquals(bytes, vm.state.value.imageBytes)

        feed.gate = null
        feed.failCreate = false
        val posted = async { vm.effect.first() }
        vm.onIntent(ComposeContract.Intent.Submit)
        assertIs<ComposeContract.Effect.Posted>(posted.await())
        assertEquals(1, media.uploadCalls)
        assertEquals(2, feed.createCalls)
        assertEquals("upload-1", feed.lastAttachment?.mediaUploadId)
    }

    @Test
    fun compose_sessionSwitchDuringUploadCancelsPublish() = runTest {
        val feed = FakeComposeFeedRepository()
        val media = FakeComposeMediaRepository().apply { gate = CompletableDeferred() }
        val store = PostInteractionStore(feed, dispatchers)
        val vm = createVm(feed = feed, media = media, store = store)

        vm.onIntent(ComposeContract.Intent.ImageSelected(byteArrayOf(1, 2)))
        vm.onIntent(ComposeContract.Intent.Submit)
        store.clearSession()
        media.gate!!.complete(Unit)

        assertEquals(0, feed.createCalls)
        assertTrue(store.posts.value.isEmpty())
    }
}

internal fun samplePost(id: String = "post-1", body: String = "Hello"): Post = Post(
    id = id,
    authorId = "author-$id",
    authorUsername = "alice",
    authorFullname = "Alice",
    authorAvatarUrl = null,
    authorIsVerified = false,
    createdAt = Instant.fromEpochMilliseconds(0),
    content = PostContent.Text(body),
    replyToId = null,
    originalPostId = null,
    engagement = PostEngagement(0, 0, 0, 0, 0),
    viewerActions = ViewerActions(liked = false, bookmarked = false, reposted = false, muted = false),
    threadId = "thread-$id",
)

internal class FakeComposeFeedRepository : FeedRepository {
    var createCalls = 0
    var quoteCalls = 0
    var editCalls = 0
    var failCreate = false
    var failQuote = false
    var failEdit = false
    var gate: CompletableDeferred<Unit>? = null
    var lastVisibility: PostVisibility? = null
    var lastCategory: PostCategory? = null
    var lastCatalog: CatalogItem? = null
    var lastAttachment: UploadedMedia? = null
    var lastEditedBody: String? = null
    var lastQuotedMessageId: String? = null

    override suspend fun createPost(
        content: PostContent,
        visibility: PostVisibility,
        attachment: UploadedMedia?,
        category: PostCategory?,
        catalog: CatalogItem?,
    ): AppResult<Post, AppError> {
        createCalls++
        lastVisibility = visibility
        lastCategory = category
        lastCatalog = catalog
        lastAttachment = attachment
        gate?.await()
        return if (failCreate) {
            AppResult.failure(AppError.Network.NoConnection())
        } else {
            AppResult.success(samplePost("created").copy(content = content, visibility = visibility))
        }
    }

    override suspend fun quotePost(
        messageId: String,
        content: PostContent,
        attachment: UploadedMedia?,
    ): AppResult<Post, AppError> {
        quoteCalls++
        lastQuotedMessageId = messageId
        return if (failQuote) {
            AppResult.failure(AppError.Network.ClientError(400, "Cannot quote"))
        } else {
            AppResult.success(samplePost("quoted").copy(content = content))
        }
    }

    override suspend fun editMessage(messageId: String, body: String): AppResult<Post, AppError> {
        editCalls++
        lastEditedBody = body
        return if (failEdit) {
            AppResult.failure(AppError.Network.NoConnection())
        } else {
            AppResult.success(samplePost(messageId, body))
        }
    }

    override suspend fun fetchTimeline(cursor: PageCursor): AppResult<PagedResult<Post>, AppError> =
        AppResult.success(PagedResult.empty())

    override suspend fun fetchCategoryFeed(category: PostCategory, cursor: PageCursor): AppResult<PagedResult<Post>, AppError> =
        AppResult.success(PagedResult.empty())

    override suspend fun fetchUserPosts(userId: String, cursor: PageCursor): AppResult<PagedResult<Post>, AppError> =
        AppResult.success(PagedResult.empty())

    override suspend fun fetchUserReposts(userId: String, cursor: PageCursor): AppResult<PagedResult<Post>, AppError> =
        AppResult.success(PagedResult.empty())

    override suspend fun fetchUserLikes(userId: String, cursor: PageCursor): AppResult<PagedResult<Post>, AppError> =
        AppResult.success(PagedResult.empty())

    override suspend fun fetchPost(id: String, threadId: String?): AppResult<Post, AppError> =
        AppResult.success(samplePost(id))

    override suspend fun fetchThread(rootId: String, threadId: String?): AppResult<PostThread, AppError> =
        AppResult.success(PostThread(samplePost(rootId)))

    override suspend fun createPost(content: PostContent, anonymous: Boolean): AppResult<Post, AppError> =
        AppResult.success(samplePost("created"))

    override suspend fun deletePost(id: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun undoDelete(id: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun like(id: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun unlike(id: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun repost(id: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun unrepost(id: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun bookmark(id: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun unbookmark(id: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun fetchBookmarks(cursor: PageCursor): AppResult<PagedResult<Post>, AppError> =
        AppResult.success(PagedResult.empty())

    override suspend fun fetchPostLikers(postId: String, cursor: PageCursor): AppResult<PagedResult<User>, AppError> =
        AppResult.success(PagedResult.empty())

    override suspend fun fetchReposters(messageId: String, cursor: PageCursor): AppResult<PagedResult<User>, AppError> =
        AppResult.success(PagedResult.empty())
}

internal class FakeComposeMediaRepository : MediaRepository {
    var uploadCalls = 0
    var lastForReply: Boolean? = null
    var failUpload = false
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun uploadImage(localPath: String): AppResult<String, AppError> =
        AppResult.success("https://cdn.onvo.test/img.jpg")

    override suspend fun uploadImage(
        bytes: ByteArray,
        purpose: UploadPurpose,
        forReply: Boolean,
    ): AppResult<UploadedMedia, AppError> {
        uploadCalls++
        lastForReply = forReply
        gate?.await()
        return if (failUpload) {
            AppResult.failure(AppError.Network.NoConnection())
        } else {
            AppResult.success(UploadedMedia("image/jpeg", "https://cdn.onvo.test/img.jpg", "upload-$uploadCalls"))
        }
    }
}
