package me.onvo.presentation.feature.dms

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.ui.UiText
import me.onvo.domain.common.PageCursor
import me.onvo.domain.common.PagedResult
import me.onvo.domain.feature.feed.MediaKind
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.feed.PostMedia
import me.onvo.domain.feature.messaging.Message
import me.onvo.domain.repository.DirectConversation
import me.onvo.domain.repository.DirectMessagesRepository
import me.onvo.presentation.feature.profile.CollectionDispatchers

@OptIn(ExperimentalCoroutinesApi::class)
class DirectMessagesFeatureTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun unreadStoreReadsDedicatedEndpointIndependentlyOfInbox() = runTest {
        val repo = FakeDirectMessagesRepository(unreadCountResult = AppResult.success(7))
        val store = DirectMessagesUnreadStore(repo, CollectionDispatchers(dispatcher))

        store.refresh()

        assertEquals(7, store.unreadCount.value)
        assertEquals(1, repo.unreadCountCalls)

        repo.unreadCountResult = AppResult.failure(AppError.Network.NoConnection())
        store.refresh()
        // Retains previous value on transient network error.
        assertEquals(7, store.unreadCount.value)

        store.clear()
        assertEquals(0, store.unreadCount.value)
    }

    @Test
    fun conversationsPaginationDeduplicatesAndRetryKeepsLoadedRows() = runTest {
        val repo = FakeDirectMessagesRepository(unreadCountResult = AppResult.success(3))
        val cursor2 = PageCursor.IdRange(lastId = "c2")
        repo.conversationPages += AppResult.success(
            PagedResult(
                items = persistentListOf(conversation("1", unread = 2), conversation("2", unread = 1)),
                nextCursor = cursor2,
                hasMore = true,
            ),
        )
        repo.conversationPages += AppResult.failure(AppError.Network.NoConnection())
        repo.conversationPages += AppResult.success(
            PagedResult(
                items = persistentListOf(conversation("2", unread = 1), conversation("3", unread = 0)),
                nextCursor = null,
                hasMore = false,
            ),
        )
        val store = DirectMessagesUnreadStore(repo, CollectionDispatchers(dispatcher))
        val vm = DirectMessagesViewModel(repo, store, CollectionDispatchers(dispatcher))

        vm.loadInitial()
        assertEquals(listOf("1", "2"), vm.state.value.conversations.map { it.userId })
        assertTrue(vm.state.value.hasMore)
        assertEquals(3, store.unreadCount.value)

        vm.loadMore()
        assertTrue(vm.state.value.failed)
        assertEquals(listOf("1", "2"), vm.state.value.conversations.map { it.userId })

        vm.retry()
        assertFalse(vm.state.value.failed)
        assertFalse(vm.state.value.hasMore)
        assertEquals(listOf("1", "2", "3"), vm.state.value.conversations.map { it.userId })
    }

    @Test
    fun threadDisplaysOldestFirstPrependsEarlierAndMarksRead() = runTest {
        val repo = FakeDirectMessagesRepository(unreadCountResult = AppResult.success(0))
        val olderCursor = PageCursor.IdRange(lastId = "older")
        // Server sends newest-first: m4, m3
        repo.threadPages += AppResult.success(
            PagedResult(
                items = persistentListOf(dm("m4", "newest"), dm("m3", "mid")),
                nextCursor = olderCursor,
                hasMore = true,
            ),
        )
        // Earlier page newest-first: m3 (overlap), m2, m1
        repo.threadPages += AppResult.success(
            PagedResult(
                items = persistentListOf(dm("m3", "mid"), dm("m2", "older"), dm("m1", "oldest")),
                nextCursor = null,
                hasMore = false,
            ),
        )
        val store = DirectMessagesUnreadStore(repo, CollectionDispatchers(dispatcher))
        store.setCount(4)
        val vm = DirectThreadViewModel(repo, store, CollectionDispatchers(dispatcher))

        vm.open("42", "sara")

        assertEquals(listOf("m3", "m4"), vm.state.value.messages.map { it.id })
        assertEquals(listOf("42"), repo.readPeers)
        assertEquals(0, store.unreadCount.value)
        assertTrue(vm.state.value.hasMore)

        vm.loadEarlier()

        assertEquals(listOf("m1", "m2", "m3", "m4"), vm.state.value.messages.map { it.id })
        assertFalse(vm.state.value.hasMore)
        // Marking read fires only on reset, not on loading earlier messages.
        assertEquals(listOf("42"), repo.readPeers)
    }

    @Test
    fun threadRejectsMessagesOver5000CharactersWithoutClearingDraft() = runTest {
        val repo = FakeDirectMessagesRepository()
        repo.threadPages += AppResult.success(PagedResult.empty())
        val store = DirectMessagesUnreadStore(repo, CollectionDispatchers(dispatcher))
        val vm = DirectThreadViewModel(repo, store, CollectionDispatchers(dispatcher))
        val effects = mutableListOf<DirectThreadViewModel.Effect>()
        backgroundScope.launch(dispatcher) { vm.effect.toList(effects) }

        vm.open("42", "sara")
        val oversized = "a".repeat(DirectThreadViewModel.MAX_DM_CHARACTERS + 1)
        vm.editDraft(oversized)
        vm.send()

        assertTrue(repo.sentMessages.isEmpty())
        assertEquals(oversized, vm.state.value.draft)
        val err = assertIs<DirectThreadViewModel.Effect.ShowError>(effects.single())
        assertEquals(UiText.Resource("dm.long"), err.message)
    }

    @Test
    fun failedSendRetainsDraftAndPeerSwitchNeverSendsToOldPeer() = runTest {
        val repo = FakeDirectMessagesRepository()
        repo.threadPages += AppResult.success(PagedResult.empty())
        repo.threadPages += AppResult.success(PagedResult.empty())
        val deferredSend = CompletableDeferred<AppResult<String, AppError>>()
        repo.nextSendDeferred = deferredSend
        val store = DirectMessagesUnreadStore(repo, CollectionDispatchers(dispatcher))
        val vm = DirectThreadViewModel(repo, store, CollectionDispatchers(dispatcher))

        vm.open("2", "alice")
        vm.editDraft("  hello  ")
        vm.send()
        assertTrue(vm.state.value.sending)

        // Switch peers while send is in flight.
        vm.open("9", "bob")
        deferredSend.complete(AppResult.success("msg-99"))

        assertEquals("9", vm.state.value.peerUserId)
        assertTrue(vm.state.value.messages.isEmpty())
        assertEquals(listOf("2" to "hello"), repo.sentMessages)
    }

    @Test
    fun refreshNeverDropsLocallySentMessageAndPreservesMediaDms() = runTest {
        val repo = FakeDirectMessagesRepository()
        val mediaDm = Message(
            id = "m-img",
            conversationId = "42",
            senderId = "42",
            senderUsername = "sara",
            createdAt = Instant.fromEpochSeconds(100),
            content = PostContent.Media(
                text = "Look",
                media = persistentListOf(PostMedia("https://cdn.onvo.me/1.jpg", MediaKind.Image, 800, 600)),
            ),
            isAnonymous = false,
            isFromMe = false,
            replyToMessageId = null,
        )
        repo.threadPages += AppResult.success(PagedResult(listOf(mediaDm).toPersistentList(), null, false))
        // Stale server response after send doesn't contain the new message yet.
        repo.threadPages += AppResult.success(PagedResult(listOf(mediaDm).toPersistentList(), null, false))
        val store = DirectMessagesUnreadStore(repo, CollectionDispatchers(dispatcher))
        val vm = DirectThreadViewModel(repo, store, CollectionDispatchers(dispatcher))

        vm.open("42", "sara")
        assertIs<PostContent.Media>(vm.state.value.messages.single().content)

        vm.editDraft("Nice photo!")
        vm.send()
        assertEquals(listOf("m-img", "sent-1"), vm.state.value.messages.map { it.id })

        vm.refresh()
        assertEquals(listOf("m-img", "sent-1"), vm.state.value.messages.map { it.id })
    }

    @Test
    fun refreshSupersedesInFlightLoadEarlierAndDiscardsStaleOlderPage() = runTest {
        val repo = FakeDirectMessagesRepository()
        val olderCursor = PageCursor.IdRange(lastId = "older")
        repo.threadPages += AppResult.success(
            PagedResult(persistentListOf(dm("m2", "two")), nextCursor = olderCursor, hasMore = true),
        )
        val deferredEarlier = CompletableDeferred<AppResult<PagedResult<Message>, AppError>>()
        repo.threadPages += AppResult.success(
            PagedResult(persistentListOf(dm("m3", "fresh")), nextCursor = null, hasMore = false),
        )
        val store = DirectMessagesUnreadStore(repo, CollectionDispatchers(dispatcher))
        val vm = DirectThreadViewModel(repo, store, CollectionDispatchers(dispatcher))

        vm.open("42", "sara")
        repo.nextThreadDeferred = deferredEarlier
        vm.loadEarlier()
        assertTrue(vm.state.value.isLoadingEarlier)

        vm.refresh()
        assertFalse(vm.state.value.isLoadingEarlier)
        assertEquals(listOf("m3"), vm.state.value.messages.map { it.id })

        // Completing the cancelled earlier request must not corrupt the refreshed thread.
        deferredEarlier.complete(
            AppResult.success(PagedResult(persistentListOf(dm("m1", "stale")), nextCursor = null, hasMore = false)),
        )
        assertEquals(listOf("m3"), vm.state.value.messages.map { it.id })
    }
}

private class FakeDirectMessagesRepository(
    var unreadCountResult: AppResult<Int, AppError> = AppResult.success(0),
) : DirectMessagesRepository {
    val conversationPages = ArrayDeque<AppResult<PagedResult<DirectConversation>, AppError>>()
    val threadPages = ArrayDeque<AppResult<PagedResult<Message>, AppError>>()
    val readPeers = mutableListOf<String>()
    val sentMessages = mutableListOf<Pair<String, String>>()
    var unreadCountCalls = 0
    var nextThreadDeferred: CompletableDeferred<AppResult<PagedResult<Message>, AppError>>? = null
    var nextSendDeferred: CompletableDeferred<AppResult<String, AppError>>? = null
    private var nextId = 1

    override suspend fun conversations(cursor: PageCursor): AppResult<PagedResult<DirectConversation>, AppError> =
        conversationPages.removeFirstOrNull() ?: AppResult.success(PagedResult.empty())

    override suspend fun fetchConversation(id: String, cursor: PageCursor): AppResult<PagedResult<Message>, AppError> {
        nextThreadDeferred?.let { deferred ->
            nextThreadDeferred = null
            return deferred.await()
        }
        return threadPages.removeFirstOrNull() ?: AppResult.success(PagedResult.empty())
    }

    override suspend fun sendPrivateMessage(peerId: String, text: String): AppResult<String, AppError> {
        sentMessages += peerId to text
        nextSendDeferred?.let { deferred ->
            nextSendDeferred = null
            return deferred.await()
        }
        return AppResult.success("sent-${nextId++}")
    }

    override suspend fun readConversation(peerId: String): EmptyResult<AppError> {
        readPeers += peerId
        return AppResult.success(Unit)
    }

    override suspend fun unreadCount(): AppResult<Int, AppError> {
        unreadCountCalls++
        return unreadCountResult
    }
}

private fun dm(id: String, body: String, fromMe: Boolean = false) = Message(
    id = id,
    conversationId = "42",
    senderId = if (fromMe) "me" else "42",
    senderUsername = if (fromMe) "me" else "sara",
    createdAt = Instant.fromEpochSeconds(100),
    content = PostContent.Text(body),
    isAnonymous = false,
    isFromMe = fromMe,
    replyToMessageId = null,
)

private fun conversation(userId: String, unread: Int) = DirectConversation(
    userId = userId,
    username = "user$userId",
    displayName = "User $userId",
    avatarUrl = null,
    lastMessage = dm("last-$userId", "Hi $userId"),
    unread = unread > 0,
    unreadCount = unread,
)
