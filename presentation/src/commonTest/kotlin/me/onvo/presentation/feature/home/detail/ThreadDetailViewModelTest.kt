package me.onvo.presentation.feature.home.detail

import androidx.lifecycle.viewModelScope
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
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
import me.onvo.domain.feature.feed.PostVisibility
import me.onvo.domain.feature.feed.ViewerActions
import me.onvo.domain.feature.media.UploadedMedia
import me.onvo.domain.feature.messaging.InboxBucket
import me.onvo.domain.feature.messaging.InboxRules
import me.onvo.domain.feature.messaging.InboxTab
import me.onvo.domain.feature.messaging.Message
import me.onvo.domain.feature.profile.User
import me.onvo.domain.repository.FeedRepository
import me.onvo.domain.repository.MessagingRepository
import me.onvo.presentation.feature.home.detail.ThreadDetailContract.Effect
import me.onvo.presentation.feature.home.detail.ThreadDetailContract.Intent

@OptIn(ExperimentalCoroutinesApi::class)
class ThreadDetailViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val dispatchers = object : DispatcherProvider {
        override val main = dispatcher
        override val io = dispatcher
        override val default = dispatcher
        override val unconfined = dispatcher
    }
    private val scopes = mutableListOf<CoroutineScope>()

    private val rootPost = samplePost(id = "answer-1", threadId = "post-1", authorId = "user-1", isRoot = true)
    private val firstReply = samplePost(id = "reply-1", threadId = "post-1", replyToId = "answer-1", isRoot = false)
    private val nestedReply = samplePost(id = "reply-2", threadId = "post-1", replyToId = "reply-1", isRoot = false)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        scopes.forEach { it.cancel() }
        scopes.clear()
        Dispatchers.resetMain()
    }

    private fun createVm(
        feed: FakeThreadFeedRepository = FakeThreadFeedRepository(PostThread(rootPost, persistentListOf(firstReply))),
        messaging: FakeThreadMessagingRepository = FakeThreadMessagingRepository(),
        store: PostInteractionStore = PostInteractionStore(feed, dispatchers),
        viewer: MutableStateFlow<ThreadViewerIdentity> = MutableStateFlow(ThreadViewerIdentity(userId = "user-1")),
        recordedOpens: MutableList<String> = mutableListOf(),
        replyAddedPosts: MutableList<String> = mutableListOf(),
    ): ThreadDetailViewModel = ThreadDetailViewModel(
        feedRepository = feed,
        messagingRepository = messaging,
        interactions = store,
        dispatchers = dispatchers,
        viewerIdentity = viewer,
        onRecordOpenEvent = { recordedOpens += it },
        onReplyAdded = { replyAddedPosts += it },
    ).also { scopes += it.viewModelScope }

    @Test
    fun load_populates_thread_and_records_open_event() = runTest {
        val recordedOpens = mutableListOf<String>()
        val vm = createVm(recordedOpens = recordedOpens)

        vm.onIntent(Intent.Load(postId = "post-1"))

        assertEquals(ThreadLoadState.Loaded, vm.state.value.loadState)
        assertEquals("answer-1", vm.state.value.thread?.root?.id)
        assertEquals(listOf("r-reply-1"), vm.state.value.replyEntries.map { it.id })
        assertEquals(listOf("answer-1"), recordedOpens)
        assertTrue(vm.state.value.isOwnAnswer)
    }

    @Test
    fun stale_load_response_is_discarded_when_newer_load_starts() = runTest {
        val gateFirst = CompletableDeferred<Unit>()
        val feed = FakeThreadFeedRepository(PostThread(rootPost, persistentListOf(firstReply)))
        val secondRoot = samplePost(id = "answer-2", threadId = "post-2", authorId = "user-2", isRoot = true)
        feed.perThread["post-1"] = {
            gateFirst.await()
            AppResult.success(PostThread(rootPost, persistentListOf(firstReply)))
        }
        feed.perThread["post-2"] = {
            AppResult.success(PostThread(secondRoot, persistentListOf()))
        }
        val vm = createVm(feed = feed)

        vm.onIntent(Intent.Load(postId = "post-1"))
        vm.onIntent(Intent.Load(postId = "post-2"))
        gateFirst.complete(Unit)

        assertEquals("post-2", vm.state.value.postId)
        assertEquals("answer-2", vm.state.value.thread?.root?.id)
        assertEquals(ThreadLoadState.Loaded, vm.state.value.loadState)
    }

    @Test
    fun focus_message_id_resolves_target_entry_and_sent_reply_takes_precedence() = runTest {
        val feed = FakeThreadFeedRepository(PostThread(rootPost, persistentListOf(firstReply, nestedReply)))
        val messaging = FakeThreadMessagingRepository()
        val confirmed = samplePost(id = "reply-new", threadId = "post-1", replyToId = "answer-1", isRoot = false)
        messaging.nextReply = AppResult.success(confirmed)
        val vm = createVm(feed = feed, messaging = messaging)

        vm.onIntent(Intent.Load(postId = "post-1", focusMessageId = "reply-2"))
        assertEquals("r-reply-2", vm.state.value.targetEntryId)

        vm.onIntent(Intent.SendReply("Hello there"))
        assertEquals("r-reply-new", vm.state.value.targetEntryId)
    }

    @Test
    fun http_404_and_403_transition_to_gone_state_and_clear_thread() = runTest {
        val feed = FakeThreadFeedRepository(PostThread(rootPost, persistentListOf(firstReply)))
        val vm = createVm(feed = feed)

        vm.onIntent(Intent.Load(postId = "post-1"))
        assertEquals(ThreadLoadState.Loaded, vm.state.value.loadState)

        feed.defaultResponse = AppResult.failure(AppError.Network.ClientError(404, "Not found"))
        vm.onIntent(Intent.Refresh)
        assertEquals(ThreadLoadState.Gone, vm.state.value.loadState)
        assertNull(vm.state.value.thread)
        assertTrue(vm.state.value.replyEntries.isEmpty())

        feed.defaultResponse = AppResult.failure(AppError.Network.ClientError(403, "Forbidden"))
        vm.onIntent(Intent.Load(postId = "post-99", force = true))
        assertEquals(ThreadLoadState.Gone, vm.state.value.loadState)
        assertNull(vm.state.value.thread)
    }

    @Test
    fun refresh_failure_keeps_loaded_thread_and_emits_error_effect() = runTest {
        val feed = FakeThreadFeedRepository(PostThread(rootPost, persistentListOf(firstReply)))
        val vm = createVm(feed = feed)
        vm.onIntent(Intent.Load(postId = "post-1"))

        feed.defaultResponse = AppResult.failure(AppError.Network.NoConnection())
        val errorEffect = async { vm.effect.first() }
        vm.onIntent(Intent.Refresh)

        assertNotNull(vm.state.value.thread)
        assertFalse(vm.state.value.isRefreshing)
        assertEquals(ThreadLoadState.Loaded, vm.state.value.loadState)
        val effect = assertIs<Effect.ShowError>(errorEffect.await())
        assertEquals(UiText.Resource("toast.networkError"), effect.message)
    }

    @Test
    fun optimistic_like_bookmark_repost_delegate_to_store_and_rollback_on_failure() = runTest {
        val feed = FakeThreadFeedRepository(PostThread(rootPost, persistentListOf()))
        val store = PostInteractionStore(feed, dispatchers)
        val vm = createVm(feed = feed, store = store)
        vm.onIntent(Intent.Load(postId = "post-1"))

        vm.onIntent(Intent.ToggleLike)
        assertTrue(vm.state.value.thread?.root?.viewerActions?.liked == true)
        assertEquals(1, vm.state.value.thread?.root?.engagement?.likeCount)

        vm.onIntent(Intent.ToggleBookmark)
        assertTrue(vm.state.value.thread?.root?.viewerActions?.bookmarked == true)

        feed.repostResult = AppResult.failure(AppError.Network.NoConnection())
        val errorEffect = async { vm.effect.first() }
        vm.onIntent(Intent.ToggleRepost)
        assertFalse(vm.state.value.thread?.root?.viewerActions?.reposted == true)
        assertEquals(0, vm.state.value.thread?.root?.engagement?.repostCount)
        assertIs<Effect.ShowError>(errorEffect.await())
    }

    @Test
    fun send_reply_shows_pending_then_confirms_and_emits_reply_added_only_for_direct_root_reply() = runTest {
        val feed = FakeThreadFeedRepository(PostThread(rootPost, persistentListOf(firstReply)))
        val messaging = FakeThreadMessagingRepository()
        val replyAdded = mutableListOf<String>()
        val vm = createVm(feed = feed, messaging = messaging, replyAddedPosts = replyAdded)
        vm.onIntent(Intent.Load(postId = "post-1"))

        val gate = CompletableDeferred<Unit>()
        messaging.gate = gate
        messaging.nextReply = AppResult.success(
            samplePost(id = "reply-direct", threadId = "post-1", replyToId = "answer-1", isRoot = false),
        )

        vm.onIntent(Intent.SendReply("  Direct reply  "))
        assertTrue(vm.state.value.isSending)
        assertEquals(1, vm.state.value.pending.size)
        assertEquals("Direct reply", vm.state.value.pending.first().body)

        gate.complete(Unit)
        assertFalse(vm.state.value.isSending)
        assertTrue(vm.state.value.pending.isEmpty())
        assertEquals("reply-direct", vm.state.value.sentMessageId)
        assertEquals(1, vm.state.value.thread?.root?.engagement?.replyCount)
        assertEquals(listOf("post-1"), replyAdded)

        // Nested reply should NOT fire root reply-added notification (matches iOS).
        messaging.gate = null
        messaging.nextReply = AppResult.success(
            samplePost(id = "reply-nested", threadId = "post-1", replyToId = "reply-1", isRoot = false),
        )
        vm.onIntent(Intent.SetReplyingTo(firstReply))
        vm.onIntent(Intent.SendReply("Nested reply"))
        assertEquals(listOf("post-1"), replyAdded)
        assertNull(vm.state.value.replyingTo)
    }

    @Test
    fun failed_pending_reply_can_be_retried_and_cancelled() = runTest {
        val feed = FakeThreadFeedRepository(PostThread(rootPost, persistentListOf()))
        val messaging = FakeThreadMessagingRepository()
        messaging.nextReply = AppResult.failure(AppError.Network.NoConnection())
        val vm = createVm(feed = feed, messaging = messaging)
        vm.onIntent(Intent.Load(postId = "post-1"))

        vm.onIntent(Intent.SendReply("Will fail first"))
        assertEquals(1, vm.state.value.pending.size)
        assertTrue(vm.state.value.pending.first().failed)
        val pendingId = vm.state.value.pending.first().id

        // Retry succeeds
        messaging.nextReply = AppResult.success(
            samplePost(id = "reply-retried", threadId = "post-1", replyToId = "answer-1", isRoot = false),
        )
        vm.onIntent(Intent.RetryPending(pendingId))
        assertTrue(vm.state.value.pending.isEmpty())
        assertTrue(vm.state.value.replyEntries.any { it.id == "r-reply-retried" })

        // Failed reply can be cancelled cleanly
        messaging.nextReply = AppResult.failure(AppError.Network.NoConnection())
        vm.onIntent(Intent.SendReply("Cancel me"))
        val cancelId = vm.state.value.pending.first().id
        vm.onIntent(Intent.CancelPending(cancelId))
        assertTrue(vm.state.value.pending.isEmpty())
    }

    @Test
    fun reply_confirmed_during_inflight_refresh_survives_lagging_response() = runTest {
        val feed = FakeThreadFeedRepository(PostThread(rootPost, persistentListOf(firstReply)))
        val messaging = FakeThreadMessagingRepository()
        val vm = createVm(feed = feed, messaging = messaging)
        vm.onIntent(Intent.Load(postId = "post-1"))

        val refreshGate = CompletableDeferred<Unit>()
        feed.perThread["post-1"] = {
            refreshGate.await()
            AppResult.success(PostThread(rootPost, persistentListOf(firstReply)))
        }
        vm.onIntent(Intent.Refresh)

        messaging.nextReply = AppResult.success(
            samplePost(id = "reply-mid-load", threadId = "post-1", replyToId = "answer-1", isRoot = false),
        )
        vm.onIntent(Intent.SendReply("Sent during refresh"))
        refreshGate.complete(Unit)

        assertEquals(listOf("r-reply-1", "r-reply-mid-load"), vm.state.value.replyEntries.map { it.id })
    }

    @Test
    fun depth_2_ordering_handles_deep_chains_cycles_and_interleaved_pending() {
        val chain = (1..20).map { index ->
            samplePost(
                id = "c-$index",
                threadId = "post-1",
                replyToId = if (index == 1) "answer-1" else "c-${index - 1}",
                isRoot = false,
            )
        }
        val cycleA = samplePost(id = "cyc-a", threadId = "post-1", replyToId = "cyc-b", isRoot = false)
        val cycleB = samplePost(id = "cyc-b", threadId = "post-1", replyToId = "cyc-a", isRoot = false)
        val thread = PostThread(rootPost, (chain + cycleA + cycleB).let { persistentListOf(*it.toTypedArray()) })
        val pendingUnderC1 = PendingReply(id = "p1", body = "under c1", parentMessageId = "c-1")
        val pendingUnderRoot = PendingReply(id = "p2", body = "under root", parentMessageId = null)

        val entries = buildReplyEntries(thread, listOf(pendingUnderC1, pendingUnderRoot))

        // Depth is capped at 2 for deeply nested chain nodes.
        val confirmedDepths = entries.filterIsInstance<ReplyEntry.Confirmed>().associate { it.post.id to it.depth }
        assertEquals(0, confirmedDepths["c-1"])
        assertEquals(1, confirmedDepths["c-2"])
        assertEquals(2, confirmedDepths["c-3"])
        assertEquals(2, confirmedDepths["c-20"])
        // Both cycle nodes visited once without infinite loop.
        assertNotNull(confirmedDepths["cyc-a"])
        assertNotNull(confirmedDepths["cyc-b"])
        // Pending reply under c-1 sits immediately after c-1 at depth 1.
        val c1Idx = entries.indexOfFirst { it.id == "r-c-1" }
        assertEquals("p-p1", entries[c1Idx + 1].id)
        assertEquals(1, entries[c1Idx + 1].depth)
        // Root-level pending sits at depth 0 at the end.
        assertEquals("p-p2", entries.last().id)
        assertEquals(0, entries.last().depth)
    }

    @Test
    fun session_clear_resets_state_and_viewer_identity_updates_ownership() = runTest {
        val viewer = MutableStateFlow(ThreadViewerIdentity(userId = "other-user"))
        val feed = FakeThreadFeedRepository(PostThread(rootPost, persistentListOf(firstReply)))
        val store = PostInteractionStore(feed, dispatchers)
        val vm = createVm(feed = feed, store = store, viewer = viewer)

        vm.onIntent(Intent.Load(postId = "post-1"))
        assertFalse(vm.state.value.isOwnAnswer)

        viewer.value = ThreadViewerIdentity(userId = "user-1")
        assertTrue(vm.state.value.isOwnAnswer)

        store.clearSession()
        assertNull(vm.state.value.thread)
        assertTrue(vm.state.value.replyEntries.isEmpty())
    }
}

private fun samplePost(
    id: String,
    threadId: String,
    authorId: String = "author-$id",
    replyToId: String? = null,
    isRoot: Boolean = true,
): Post = Post(
    id = id,
    authorId = authorId,
    authorUsername = "user_$id",
    authorFullname = "User $id",
    authorAvatarUrl = null,
    authorIsVerified = false,
    createdAt = Instant.fromEpochSeconds(1_750_000_000L),
    content = PostContent.Text("Body $id"),
    replyToId = replyToId,
    originalPostId = null,
    engagement = PostEngagement(likeCount = 0, replyCount = 0, repostCount = 0, bookmarkCount = 0, viewCount = 0),
    viewerActions = ViewerActions(liked = false, bookmarked = false, reposted = false, muted = false),
    threadId = threadId,
    visibility = PostVisibility.Public,
    isRoot = isRoot,
)

private class FakeThreadFeedRepository(
    initial: PostThread,
) : FeedRepository {
    var defaultResponse: AppResult<PostThread, AppError> = AppResult.success(initial)
    val perThread = mutableMapOf<String, suspend () -> AppResult<PostThread, AppError>>()
    var likeResult: EmptyResult<AppError> = AppResult.success(Unit)
    var bookmarkResult: EmptyResult<AppError> = AppResult.success(Unit)
    var repostResult: EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun fetchThread(rootId: String, threadId: String?): AppResult<PostThread, AppError> {
        val key = threadId ?: rootId
        perThread[key]?.let { return it() }
        return defaultResponse
    }

    override suspend fun like(id: String): EmptyResult<AppError> = likeResult
    override suspend fun unlike(id: String): EmptyResult<AppError> = likeResult
    override suspend fun bookmark(id: String): EmptyResult<AppError> = bookmarkResult
    override suspend fun unbookmark(id: String): EmptyResult<AppError> = bookmarkResult
    override suspend fun repost(id: String): EmptyResult<AppError> = repostResult
    override suspend fun unrepost(id: String): EmptyResult<AppError> = repostResult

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
        AppResult.failure(AppError.Local.NotFound(id))
    override suspend fun createPost(content: PostContent, anonymous: Boolean): AppResult<Post, AppError> =
        AppResult.failure(AppError.Unknown())
    override suspend fun deletePost(id: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun undoDelete(id: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun fetchBookmarks(cursor: PageCursor): AppResult<PagedResult<Post>, AppError> =
        AppResult.success(PagedResult.empty())
    override suspend fun fetchPostLikers(postId: String, cursor: PageCursor): AppResult<PagedResult<User>, AppError> =
        AppResult.success(PagedResult.empty())
    override suspend fun fetchReposters(messageId: String, cursor: PageCursor): AppResult<PagedResult<User>, AppError> =
        AppResult.success(PagedResult.empty())
}

private class FakeThreadMessagingRepository : MessagingRepository {
    var nextReply: AppResult<Post, AppError> = AppResult.failure(AppError.Unknown())
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun createComment(
        postId: String,
        parentMessageId: String?,
        content: PostContent,
        anonymous: Boolean,
        attachment: UploadedMedia?,
    ): AppResult<Post, AppError> {
        gate?.await()
        return nextReply
    }

    override suspend fun fetchInbox(tab: InboxTab, cursor: PageCursor): AppResult<InboxBucket, AppError> =
        AppResult.failure(AppError.Unknown())
    override suspend fun fetchConversation(id: String, cursor: PageCursor): AppResult<PagedResult<Message>, AppError> =
        AppResult.success(PagedResult.empty())
    override suspend fun sendDirectMessage(toUserId: String, content: PostContent, anonymous: Boolean): EmptyResult<AppError> =
        AppResult.success(Unit)
    override suspend fun replyToPost(
        messageId: String,
        threadId: String?,
        content: PostContent,
        anonymous: Boolean,
    ): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun archive(conversationId: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun unarchive(conversationId: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun mute(conversationId: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun unmute(conversationId: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun deleteConversation(conversationId: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun fetchInboxRules(): AppResult<InboxRules, AppError> = AppResult.failure(AppError.Unknown())
    override suspend fun updateInboxRules(rules: InboxRules): EmptyResult<AppError> = AppResult.success(Unit)
}
