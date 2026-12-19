package me.onvo.presentation.feature.messages

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.messaging.Conversation
import me.onvo.domain.feature.messaging.InboxBucket
import me.onvo.domain.feature.messaging.InboxRules
import me.onvo.domain.feature.messaging.InboxSenderHint
import me.onvo.domain.feature.messaging.InboxTab
import me.onvo.domain.feature.messaging.Message
import me.onvo.domain.feature.messaging.MessageSnippet
import me.onvo.domain.feature.profile.User
import me.onvo.domain.repository.AppStatus
import me.onvo.domain.repository.BlockingRepository
import me.onvo.domain.repository.DirectConversation
import me.onvo.domain.repository.DirectMessagesRepository
import me.onvo.domain.repository.MessagingRepository
import me.onvo.domain.repository.QuestionActions
import me.onvo.domain.repository.SenderRegion
import me.onvo.domain.repository.StatusCounts
import me.onvo.domain.repository.StatusRepository
import me.onvo.domain.repository.StatusUser
import me.onvo.presentation.feature.dms.DirectMessagesUnreadStore
import me.onvo.presentation.feature.profile.CollectionDispatchers

@OptIn(ExperimentalCoroutinesApi::class)
class InboxAndSenderInfoViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun markSeenBatchesAtFiveAndFlushesRemainderOnDispose() = runTest {
        val messaging = FakeMessagingRepository()
        val questions = (1..7).map { sampleQuestion("q$it", unread = 1) }
        messaging.inboxPages[InboxTab.Inbox] = ArrayDeque(
            listOf(AppResult.success(InboxBucket(InboxTab.Inbox, questions.toPersistentList(), hasMore = false))),
        )
        val vm = buildInboxVm(messaging = messaging)
        vm.open()

        // First 4 items stay buffered.
        questions.take(4).forEach(vm::markSeen)
        assertTrue(messaging.seenBatches.isEmpty())

        // 5th item flushes immediately.
        vm.markSeen(questions[4])
        assertEquals(listOf(listOf("q1", "q2", "q3", "q4", "q5")), messaging.seenBatches)
        assertEquals(0, vm.state.value.items.first { it.id == "q1" }.unreadCount)

        // Remaining 2 items (<5) flush explicitly on dispose (fixes iOS bug #10).
        vm.markSeen(questions[5])
        vm.markSeen(questions[6])
        assertEquals(1, messaging.seenBatches.size)

        vm.flushPendingSeen()
        assertEquals(listOf(listOf("q1", "q2", "q3", "q4", "q5"), listOf("q6", "q7")), messaging.seenBatches)
        assertEquals(0, vm.state.value.items.first { it.id == "q7" }.unreadCount)
    }

    @Test
    fun focusModeLoadsSingleQuestionAndAnsweringStagesShareWithoutTouchingDmUnread() = runTest {
        val messaging = FakeMessagingRepository()
        val question = sampleQuestion("focus-9", body = "What is your favorite book?")
        messaging.focusMessage = AppResult.success(question)
        val dmRepo = FakeDmRepo(unread = 6)
        val statusRepo = FakeInboxStatusRepo(pendingInbox = 3)
        val dmStore = DirectMessagesUnreadStore(dmRepo, CollectionDispatchers(dispatcher))
        dmStore.refresh()

        val vm = buildInboxVm(messaging = messaging, statusRepository = statusRepo, dmUnreadStore = dmStore)
        val effects = mutableListOf<InboxViewModel.Effect>()
        backgroundScope.launch(dispatcher) { vm.effect.toList(effects) }

        vm.open(focusMessageId = "focus-9")
        assertEquals(listOf("focus-9"), vm.state.value.items.map { it.id })
        assertFalse(vm.state.value.hasMore)

        vm.onQuestionAnswered(question, postId = "post-55", answer = "Dune")
        assertTrue(vm.state.value.items.isEmpty())
        assertEquals(2, statusRepo.status.value?.counts?.pendingInbox)
        // DM unread counter remains untouched (decoupled from inbox!).
        assertEquals(6, vm.state.value.dmUnreadCount)

        val staged = assertIs<InboxViewModel.Effect.StageSharePost>(effects.single())
        assertEquals("post-55", staged.payload.postId)
        assertEquals("Dune", staged.payload.answer)
        assertEquals("What is your favorite book?", staged.payload.question)
    }

    @Test
    fun archiveDeleteUnsendAndBlockRollBackOnFailure() = runTest {
        val messaging = FakeMessagingRepository()
        val actions = FakeQuestionActions()
        val blocking = FakeInboxBlockingRepository()
        val q1 = sampleQuestion("q1", anonymous = true, moderationTarget = "vuse-abc")
        val sent1 = sampleQuestion("s1", isSent = true)
        messaging.inboxPages[InboxTab.Inbox] = ArrayDeque(
            listOf(AppResult.success(InboxBucket(InboxTab.Inbox, persistentListOf(q1), hasMore = false))),
        )
        messaging.inboxPages[InboxTab.Sent] = ArrayDeque(
            listOf(AppResult.success(InboxBucket(InboxTab.Sent, persistentListOf(sent1), hasMore = false))),
        )
        messaging.archiveResult = AppResult.failure(AppError.Network.NoConnection())
        actions.unsendResult = AppResult.failure(AppError.Network.NoConnection())
        actions.muteGuestResult = AppResult.failure(AppError.Network.NoConnection())

        val vm = buildInboxVm(messaging = messaging, questionActions = actions, blockingRepository = blocking)
        val effects = mutableListOf<InboxViewModel.Effect>()
        backgroundScope.launch(dispatcher) { vm.effect.toList(effects) }

        vm.open()
        vm.archive(q1)
        assertEquals(listOf("q1"), vm.state.value.items.map { it.id })
        assertTrue(effects.any { it is InboxViewModel.Effect.ShowError })

        effects.clear()
        vm.toggleBlock(q1)
        assertFalse(vm.isBlocked(q1))
        assertTrue(effects.any { it is InboxViewModel.Effect.ShowError })

        vm.selectTab(InboxTab.Sent)
        effects.clear()
        vm.unsend(sent1)
        assertEquals(listOf("s1"), vm.state.value.sentItems.map { it.id })
        assertTrue(effects.any { it is InboxViewModel.Effect.ShowError })
    }

    @Test
    fun senderInfoViewModelSurfacesLocationCoordinatesAndErrorsInsteadOfSwallowing() = runTest {
        val actions = FakeQuestionActions()
        val vm = SenderInfoViewModel(actions, CollectionDispatchers(dispatcher))

        actions.regionResult = AppResult.failure(AppError.Network.NoConnection())
        vm.loadLocation("q1")
        assertFalse(vm.state.value.isLoading)
        assertEquals(UiText.Resource("inbox.senderInfo.locationError"), vm.state.value.error)

        actions.regionResult = AppResult.success(
            SenderRegion(country = "Saudi Arabia", city = "Riyadh", lat = 24.7136, lng = 46.6753, precise = true),
        )
        vm.loadLocation("q1")
        assertEquals(null, vm.state.value.error)
        val loc = assertNotNull(vm.state.value.location)
        assertEquals("Riyadh", loc.city)
        assertEquals(24.7136, loc.lat)
        assertEquals(46.6753, loc.lng)
        assertTrue(loc.precise)
    }

    private fun buildInboxVm(
        messaging: FakeMessagingRepository = FakeMessagingRepository(),
        questionActions: FakeQuestionActions = FakeQuestionActions(),
        blockingRepository: FakeInboxBlockingRepository = FakeInboxBlockingRepository(),
        statusRepository: FakeInboxStatusRepo = FakeInboxStatusRepo(),
        dmUnreadStore: DirectMessagesUnreadStore = DirectMessagesUnreadStore(
            FakeDmRepo(),
            CollectionDispatchers(dispatcher),
        ),
    ) = InboxViewModel(
        messagingRepository = messaging,
        questionActions = questionActions,
        blockingRepository = blockingRepository,
        statusRepository = statusRepository,
        dmUnreadStore = dmUnreadStore,
        dispatchers = CollectionDispatchers(dispatcher),
        seenFlushScope = CoroutineScope(dispatcher),
    )
}

private class FakeMessagingRepository : MessagingRepository {
    val inboxPages = mutableMapOf<InboxTab, ArrayDeque<AppResult<InboxBucket, AppError>>>()
    val seenBatches = mutableListOf<List<String>>()
    var focusMessage: AppResult<Conversation?, AppError> = AppResult.success(null)
    var archiveResult: EmptyResult<AppError> = AppResult.success(Unit)
    var unarchiveResult: EmptyResult<AppError> = AppResult.success(Unit)
    var deleteResult: EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun fetchInboxMessage(id: String): AppResult<Conversation?, AppError> = focusMessage

    override suspend fun fetchInbox(tab: InboxTab, cursor: PageCursor): AppResult<InboxBucket, AppError> =
        inboxPages[tab]?.removeFirstOrNull()
            ?: AppResult.success(InboxBucket(tab, persistentListOf(), hasMore = false))

    override suspend fun markSeen(ids: List<String>): EmptyResult<AppError> {
        seenBatches += ids
        return AppResult.success(Unit)
    }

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
    override suspend fun archive(conversationId: String): EmptyResult<AppError> = archiveResult
    override suspend fun unarchive(conversationId: String): EmptyResult<AppError> = unarchiveResult
    override suspend fun mute(conversationId: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun unmute(conversationId: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun deleteConversation(conversationId: String): EmptyResult<AppError> = deleteResult
    override suspend fun fetchInboxRules(): AppResult<InboxRules, AppError> = error("unused")
    override suspend fun updateInboxRules(rules: InboxRules): EmptyResult<AppError> = AppResult.success(Unit)
}

private class FakeQuestionActions : QuestionActions {
    var muteGuestResult: AppResult<Boolean, AppError> = AppResult.success(true)
    var unsendResult: EmptyResult<AppError> = AppResult.success(Unit)
    var regionResult: AppResult<SenderRegion, AppError> = AppResult.success(SenderRegion(null, null))

    override suspend fun muteGuest(alias: String, mute: Boolean): AppResult<Boolean, AppError> = muteGuestResult
    override suspend fun unsend(id: String): EmptyResult<AppError> = unsendResult
    override suspend fun region(id: String): AppResult<SenderRegion, AppError> = regionResult
}

private class FakeInboxBlockingRepository : BlockingRepository {
    override suspend fun fetchBlocked(): AppResult<ImmutableList<User>, AppError> = AppResult.success(persistentListOf())
    override suspend fun block(userId: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun unblock(userId: String): EmptyResult<AppError> = AppResult.success(Unit)
}

private class FakeDmRepo(private val unread: Int = 0) : DirectMessagesRepository {
    override suspend fun conversations(cursor: PageCursor): AppResult<PagedResult<DirectConversation>, AppError> =
        AppResult.success(PagedResult.empty())
    override suspend fun fetchConversation(id: String, cursor: PageCursor): AppResult<PagedResult<Message>, AppError> =
        AppResult.success(PagedResult.empty())
    override suspend fun sendPrivateMessage(peerId: String, text: String): AppResult<String, AppError> = AppResult.success("1")
    override suspend fun readConversation(peerId: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun unreadCount(): AppResult<Int, AppError> = AppResult.success(unread)
}

private class FakeInboxStatusRepo(
    pendingInbox: Int = 0,
    plusActive: Boolean = false,
) : StatusRepository {
    private val _status = MutableStateFlow<AppStatus?>(
        AppStatus(
            user = StatusUser(id = "me", username = "me", displayName = "Me", plusActive = plusActive),
            counts = StatusCounts(pendingInbox = pendingInbox, unreadMessages = 99),
        ),
    )
    override val status: StateFlow<AppStatus?> = _status
    override suspend fun refresh(): AppResult<AppStatus, AppError> = AppResult.success(_status.value!!)
    override fun markNotificationsSeen() {}
    override fun markInboxAnswered() {
        _status.value = _status.value?.let { s ->
            val nextPending = ((s.counts.pendingInbox ?: 0) - 1).coerceAtLeast(0)
            s.copy(counts = s.counts.copy(pendingInbox = nextPending))
        }
    }
    override fun updateRequestCount(n: Int) {}
    override suspend fun markWebviewSeen(id: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun markDialogSeen(id: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun resendVerificationEmail(): EmptyResult<AppError> = AppResult.success(Unit)
    override fun clear() {
        _status.value = null
    }
}

private fun sampleQuestion(
    id: String,
    body: String = "Hello?",
    unread: Int = 1,
    anonymous: Boolean = true,
    isSent: Boolean = false,
    moderationTarget: String? = null,
) = Conversation(
    id = id,
    otherUserId = if (anonymous) "guest" else "u-$id",
    otherUsername = if (anonymous) "" else "user$id",
    otherFullName = if (anonymous) "ONVO Guest" else "User $id",
    otherAvatarUrl = null,
    isArchived = false,
    isMuted = false,
    unreadCount = unread,
    lastMessage = MessageSnippet(
        id = id,
        text = body,
        isFromMe = isSent,
        createdAt = Instant.fromEpochSeconds(1_700_000_000),
    ),
    updatedAt = Instant.fromEpochSeconds(1_700_000_000),
    isAnonymous = anonymous,
    moderationTarget = moderationTarget,
    senderHint = if (anonymous) InboxSenderHint.Locked else null,
    canUnsend = isSent,
)
