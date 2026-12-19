package me.onvo.presentation.feature.notifications

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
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
import me.onvo.domain.common.PageCursor
import me.onvo.domain.common.PagedResult
import me.onvo.domain.events.AppEvent
import me.onvo.domain.events.DefaultAppEvents
import me.onvo.domain.feature.notifications.AppNotification
import me.onvo.domain.feature.notifications.NotificationActor
import me.onvo.domain.feature.notifications.NotificationDestination
import me.onvo.domain.feature.notifications.NotificationKind
import me.onvo.domain.feature.profile.CurrentUser
import me.onvo.domain.feature.profile.User
import me.onvo.domain.feature.profile.UserSettings
import me.onvo.domain.repository.AccountDeletionType
import me.onvo.domain.repository.AppStatus
import me.onvo.domain.repository.BlockingRepository
import me.onvo.domain.repository.FollowState
import me.onvo.domain.repository.FollowerAction
import me.onvo.domain.repository.InboxPrefs
import me.onvo.domain.repository.NotificationFilter
import me.onvo.domain.repository.NotificationPrefs
import me.onvo.domain.repository.NotificationsRepository
import me.onvo.domain.repository.SafetySettings
import me.onvo.domain.repository.SettingsRepository
import me.onvo.domain.repository.SocialLinkInput
import me.onvo.domain.repository.StatusCounts
import me.onvo.domain.repository.StatusRepository
import me.onvo.domain.repository.StatusUser
import me.onvo.domain.repository.UserRepository
import me.onvo.presentation.feature.profile.CollectionDispatchers
import me.onvo.presentation.feature.profile.DeferredCollectionReply

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationsViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun selectingFilterDiscardsLateRowsAndRestartsPagination() {
        val repository = NotificationsFake()
        val model = NotificationsViewModel(repository, CollectionDispatchers(dispatcher))
        model.onIntent(NotificationsContract.Intent.SelectFilter(NotificationFilter.Replies))
        repository.requests[1].success(notification("reply"))
        repository.requests[0].success(notification("old"))
        assertEquals(listOf(NotificationFilter.All, NotificationFilter.Replies), repository.filters)
        assertEquals("reply", model.state.value.items.single().id)
        model.onIntent(NotificationsContract.Intent.SelectFilter(NotificationFilter.Replies))
        assertEquals(2, repository.requests.size)
    }

    @Test
    fun pullingDuringInitialLoadDoesNotDuplicateOrRaceThePendingFetch() {
        val repository = NotificationsFake()
        val model = NotificationsViewModel(repository, CollectionDispatchers(dispatcher))
        repeat(4) { model.onIntent(NotificationsContract.Intent.Refresh) }
        assertEquals(1, repository.requests.size)
        assertTrue(model.state.value.isLoading)
        assertFalse(model.state.value.isRefreshing)
        repository.requests[0].success(notification("1"), notification("1"), notification("2"))
        assertEquals(listOf("1", "2"), model.state.value.items.map { it.id })
        assertFalse(model.state.value.isLoading)
    }

    @Test
    fun repeatedPullsKeepOneRefreshAndPreserveRowsUntilItCompletes() {
        val repository = NotificationsFake()
        val model = NotificationsViewModel(repository, CollectionDispatchers(dispatcher))
        repository.requests[0].success(notification("old"))
        repeat(4) { model.onIntent(NotificationsContract.Intent.Refresh) }
        assertEquals(2, repository.requests.size)
        assertTrue(model.state.value.isRefreshing)
        assertFalse(model.state.value.isLoading)
        assertEquals(listOf("old"), model.state.value.items.map { it.id })
        repository.requests[1].success(notification("new"))
        assertEquals(listOf("new"), model.state.value.items.map { it.id })
        assertFalse(model.state.value.isRefreshing)
    }

    @Test
    fun failureStopsRefreshRetainsExistingNotificationsAndAllowsRetry() {
        val repository = NotificationsFake()
        val model = NotificationsViewModel(repository, CollectionDispatchers(dispatcher))
        repository.requests[0].success(notification("old"))
        model.onIntent(NotificationsContract.Intent.Refresh)
        repository.requests[1].failure()
        assertEquals(listOf("old"), model.state.value.items.map { it.id })
        assertFalse(model.state.value.isRefreshing)
        assertFalse(model.state.value.isLoading)
        assertTrue(model.state.value.error != null)
        model.onIntent(NotificationsContract.Intent.Refresh)
        assertEquals(3, repository.requests.size)
        repository.requests[2].success(notification("retried"))
        assertEquals(listOf("retried"), model.state.value.items.map { it.id })
        assertEquals(null, model.state.value.error)
    }

    @Test
    fun unexpectedTransportFailureCannotLeaveTheRefreshIndicatorRunning() {
        val repository = NotificationsFake()
        val model = NotificationsViewModel(repository, CollectionDispatchers(dispatcher))
        repository.requests[0].success(notification("old"))
        repository.throwNext = true
        model.onIntent(NotificationsContract.Intent.Refresh)
        assertFalse(model.state.value.isRefreshing)
        assertFalse(model.state.value.isLoading)
        assertEquals(listOf("old"), model.state.value.items.map { it.id })
        assertTrue(model.state.value.error != null)
    }

    @Test
    fun paginationKeepsRowsAndRetryUsesTheSameCursor() {
        val repository = NotificationsFake()
        val model = NotificationsViewModel(repository, CollectionDispatchers(dispatcher))
        val next = PageCursor.IdRange(lastId = "cursor-2")
        repository.requests[0].success(notification("1"), next = next)
        repeat(3) { model.onIntent(NotificationsContract.Intent.LoadMore) }
        assertEquals(2, repository.requests.size)
        assertEquals(next, repository.cursors.last())
        repository.requests[1].failure()
        assertEquals(listOf("1"), model.state.value.items.map { it.id })
        model.onIntent(NotificationsContract.Intent.Retry)
        assertEquals(next, repository.cursors.last())
        repository.requests[2].success(notification("1"), notification("2"))
        assertEquals(listOf("1", "2"), model.state.value.items.map { it.id })
        assertFalse(model.state.value.hasMore)
        model.onIntent(NotificationsContract.Intent.LoadMore)
        assertEquals(3, repository.requests.size)
    }

    @Test
    fun refreshSupersedesPaginationAndIgnoresLatePage() {
        val repository = NotificationsFake()
        val model = NotificationsViewModel(repository, CollectionDispatchers(dispatcher))
        repository.requests[0].success(notification("1"), next = PageCursor.IdRange(lastId = "next"))
        model.onIntent(NotificationsContract.Intent.LoadMore)
        model.onIntent(NotificationsContract.Intent.Refresh)
        repository.requests[2].success(notification("fresh"))
        repository.requests[1].success(notification("stale"))
        assertEquals(listOf("fresh"), model.state.value.items.map { it.id })
        assertFalse(model.state.value.isLoadingMore)
    }

    @Test
    fun openUsesTypedTargetAndOnlyAcknowledgedReadClearsTheCue() = runTest {
        val repository = NotificationsFake()
        val model = NotificationsViewModel(repository, CollectionDispatchers(dispatcher))
        val effects = mutableListOf<NotificationsContract.Effect>()
        backgroundScope.launch(dispatcher) { model.effect.toList(effects) }
        val n = notification("1").copy(
            kind = NotificationKind.Bookmark,
            destination = NotificationDestination.Post("post", "reply"),
        )
        repository.requests[0].success(n)
        repeat(3) { model.onIntent(NotificationsContract.Intent.ItemClicked(n)) }
        assertEquals(listOf<NotificationsContract.Effect>(NotificationsContract.Effect.Open(n.destination!!)), effects)
        assertEquals(1, repository.reads.size)
        assertFalse(model.state.value.items.single().isRead)
        repository.reads.single().complete(AppResult.success(Unit))
        assertTrue(model.state.value.items.single().isRead)
        assertTrue(model.state.value.pendingReads.isEmpty())
    }

    @Test
    fun unavailableDoesNotRouteOrReadAndExplicitReadFailureCanRetry() = runTest {
        val repository = NotificationsFake()
        val model = NotificationsViewModel(repository, CollectionDispatchers(dispatcher))
        val n = notification("1")
        repository.requests[0].success(n)
        model.onIntent(NotificationsContract.Intent.ItemClicked(n))
        assertTrue(repository.reads.isEmpty())
        model.onIntent(NotificationsContract.Intent.MarkRead(n.id))
        repository.reads[0].complete(AppResult.failure(AppError.Network.NoConnection()))
        assertFalse(model.state.value.items.single().isRead)
        assertTrue(model.state.value.pendingReads.isEmpty())
        model.onIntent(NotificationsContract.Intent.MarkRead(n.id))
        assertEquals(2, repository.reads.size)
        repository.reads[1].complete(AppResult.success(Unit))
        assertTrue(model.state.value.items.single().isRead)
    }

    @Test
    fun readCompletionCannotMarkNewGroupedActivityRead() = runTest {
        val repository = NotificationsFake()
        val model = NotificationsViewModel(repository, CollectionDispatchers(dispatcher))
        val n = notification("1")
        repository.requests[0].success(n)
        model.onIntent(NotificationsContract.Intent.MarkRead(n.id))
        model.onIntent(NotificationsContract.Intent.Refresh)
        repository.requests[1].success(n.copy(updatedAt = Instant.fromEpochMilliseconds(1000)))
        repository.reads[0].complete(AppResult.success(Unit))
        assertFalse(model.state.value.items.single().isRead)
        assertEquals("1970-01-01T00:00:00Z", repository.revisions.single())
    }

    @Test
    fun removeAndMuteSourceRollBackOptimisticallyOnFailure() = runTest {
        val repository = NotificationsFake()
        repository.removeResult = AppResult.failure(AppError.Network.NoConnection())
        repository.muteSourceResult = AppResult.failure(AppError.Network.NoConnection())
        val model = NotificationsViewModel(repository, CollectionDispatchers(dispatcher))
        val effects = mutableListOf<NotificationsContract.Effect>()
        backgroundScope.launch(dispatcher) { model.effect.toList(effects) }

        val n = notification("1").copy(destination = NotificationDestination.Post("post-7"))
        repository.requests[0].success(n)

        model.onIntent(NotificationsContract.Intent.Remove("1"))
        assertEquals(listOf("1"), model.state.value.items.map { it.id })
        assertTrue(effects.any { it is NotificationsContract.Effect.ActionFailed })

        effects.clear()
        model.onIntent(NotificationsContract.Intent.Mute("1"))
        assertEquals(listOf("1"), model.state.value.items.map { it.id })
        assertTrue(effects.any { it is NotificationsContract.Effect.ActionFailed })
    }

    @Test
    fun turnOffNotificationPrefUpdatesSettingsAndEmitsErrorFeedbackOnFailure() = runTest {
        val repository = NotificationsFake()
        val settings = FakeSettingsRepository()
        val model = NotificationsViewModel(
            repository = repository,
            dispatchers = CollectionDispatchers(dispatcher),
            settingsRepository = settings,
        )
        val effects = mutableListOf<NotificationsContract.Effect>()
        backgroundScope.launch(dispatcher) { model.effect.toList(effects) }

        model.onIntent(NotificationsContract.Intent.TurnOff(NotificationKind.PostLike))
        assertFalse(settings.savedPrefs!!.notifyNewLike)
        assertEquals(listOf<NotificationsContract.Effect>(NotificationsContract.Effect.TurnedOff), effects)

        effects.clear()
        settings.saveResult = AppResult.failure(AppError.Network.NoConnection())
        model.onIntent(NotificationsContract.Intent.TurnOff(NotificationKind.NewFollower))
        assertIs<NotificationsContract.Effect.ShowError>(effects.single())

        // Bookmark / Repost / StoryReply have no dedicated preference toggle.
        assertFalse(NotificationsViewModel.hasPreference(NotificationKind.Bookmark))
        assertFalse(NotificationsViewModel.hasPreference(NotificationKind.Repost))
        assertFalse(NotificationsViewModel.hasPreference(NotificationKind.StoryReply))
        assertTrue(NotificationsViewModel.hasPreference(NotificationKind.PostLike))
    }

    @Test
    fun followRequestApprovalRemovesRowUpdatesBadgeCountAndEmitsRelationshipEvent() = runTest {
        val repository = NotificationsFake()
        val users = FakeUserRepository(listOf(sampleUser("u1", "sara"), sampleUser("u2", "omar")))
        val status = FakeStatusRepository(unreadNotifications = 5, pendingFollowRequests = 2)
        val events = DefaultAppEvents()
        val emittedEvents = mutableListOf<AppEvent>()
        backgroundScope.launch(dispatcher) { events.events.toList(emittedEvents) }

        val model = NotificationsViewModel(
            repository = repository,
            dispatchers = CollectionDispatchers(dispatcher),
            userRepository = users,
            statusRepository = status,
            appEvents = events,
        )
        repository.requests[0].success(notification("1"))

        assertEquals(listOf("u1", "u2"), model.state.value.followRequests.map { it.id })
        assertTrue(model.state.value.showFollowRequests)

        model.onIntent(NotificationsContract.Intent.ReviewFollowRequest("u1", approve = true))
        assertEquals(listOf("u2"), model.state.value.followRequests.map { it.id })
        assertEquals(1, status.status.value?.counts?.pendingFollowRequests)
        assertEquals(listOf<AppEvent>(AppEvent.RelationshipChanged), emittedEvents)

        model.onIntent(NotificationsContract.Intent.OnAppear)
        assertTrue(status.markNotificationsSeenCalls >= 1)
    }

    @Test
    fun muteActorEmitsSuccessAndErrorFeedback() = runTest {
        val repository = NotificationsFake()
        val blocking = FakeBlockingRepository()
        val model = NotificationsViewModel(
            repository = repository,
            dispatchers = CollectionDispatchers(dispatcher),
            blockingRepository = blocking,
        )
        val effects = mutableListOf<NotificationsContract.Effect>()
        backgroundScope.launch(dispatcher) { model.effect.toList(effects) }

        model.onIntent(NotificationsContract.Intent.MuteActor("u9", "ali"))
        assertEquals(listOf("u9"), blocking.blocked)
        assertEquals(listOf<NotificationsContract.Effect>(NotificationsContract.Effect.ActorMuted("ali")), effects)

        effects.clear()
        blocking.blockResult = AppResult.failure(AppError.Network.NoConnection())
        model.onIntent(NotificationsContract.Intent.MuteActor("u10", "mona"))
        assertIs<NotificationsContract.Effect.ShowError>(effects.single())
    }
}

private class NotificationsFake : NotificationsRepository {
    val requests = mutableListOf<DeferredCollectionReply<AppNotification>>()
    val cursors = mutableListOf<PageCursor>()
    val filters = mutableListOf<NotificationFilter>()
    val reads = mutableListOf<CompletableDeferred<EmptyResult<AppError>>>()
    val revisions = mutableListOf<String>()
    var throwNext = false
    var removeResult: EmptyResult<AppError> = AppResult.success(Unit)
    var muteSourceResult: EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun fetch(cursor: PageCursor, filter: NotificationFilter): AppResult<PagedResult<AppNotification>, AppError> {
        if (throwNext) {
            throwNext = false
            error("Transport failed")
        }
        filters += filter
        cursors += cursor
        val response = DeferredCollectionReply<AppNotification>()
        requests += response
        return response.await()
    }

    override suspend fun markRead(id: String) = error("Must guard the displayed revision")

    override suspend fun markRead(id: String, expectedUpdatedAt: String): EmptyResult<AppError> {
        revisions += expectedUpdatedAt
        val response = CompletableDeferred<EmptyResult<AppError>>()
        reads += response
        return response.await()
    }

    override suspend fun remove(id: String): EmptyResult<AppError> = removeResult

    override suspend fun muteSource(postId: String): EmptyResult<AppError> = muteSourceResult
}

private class FakeSettingsRepository : SettingsRepository {
    var prefs = NotificationPrefs()
    var savedPrefs: NotificationPrefs? = null
    var saveResult: EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun fetch(): AppResult<UserSettings, AppError> = error("unused")
    override suspend fun update(section: String, key: String, value: Boolean): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun changePassword(current: String, new: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun deleteAccount(type: AccountDeletionType): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun fetchSafety(): AppResult<SafetySettings, AppError> = AppResult.success(SafetySettings())
    override suspend fun fetchInboxPrefs(): AppResult<InboxPrefs, AppError> = AppResult.success(InboxPrefs())
    override suspend fun fetchNotificationPrefs(): AppResult<NotificationPrefs, AppError> = AppResult.success(prefs)
    override suspend fun setNotifications(notifications: NotificationPrefs): EmptyResult<AppError> {
        savedPrefs = notifications
        return saveResult
    }
}

private class FakeBlockingRepository : BlockingRepository {
    val blocked = mutableListOf<String>()
    var blockResult: EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun fetchBlocked(): AppResult<ImmutableList<User>, AppError> = AppResult.success(persistentListOf())
    override suspend fun block(userId: String): EmptyResult<AppError> {
        blocked += userId
        return blockResult
    }
    override suspend fun unblock(userId: String): EmptyResult<AppError> = AppResult.success(Unit)
}

private class FakeStatusRepository(
    unreadNotifications: Int = 0,
    pendingFollowRequests: Int = 0,
) : StatusRepository {
    private val _status = MutableStateFlow<AppStatus?>(
        AppStatus(
            user = StatusUser(id = "me", username = "me"),
            counts = StatusCounts(
                unreadNotifications = unreadNotifications,
                pendingFollowRequests = pendingFollowRequests,
            ),
        ),
    )
    override val status: StateFlow<AppStatus?> = _status
    var markNotificationsSeenCalls = 0

    override suspend fun refresh(): AppResult<AppStatus, AppError> = AppResult.success(_status.value!!)
    override fun markNotificationsSeen() {
        markNotificationsSeenCalls++
        _status.value = _status.value?.let { it.copy(counts = it.counts.copy(unreadNotifications = 0)) }
    }
    override fun markInboxAnswered() {}
    override fun updateRequestCount(n: Int) {
        _status.value = _status.value?.let { it.copy(counts = it.counts.copy(pendingFollowRequests = n)) }
    }
    override suspend fun markWebviewSeen(id: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun markDialogSeen(id: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun resendVerificationEmail(): EmptyResult<AppError> = AppResult.success(Unit)
    override fun clear() {
        _status.value = null
    }
}

private class FakeUserRepository(
    private val requests: List<User>,
) : UserRepository {
    override val currentUser: Flow<CurrentUser?> = MutableStateFlow(null)
    override suspend fun fetchCurrentUser(): AppResult<CurrentUser, AppError> = error("unused")
    override suspend fun fetchUser(id: String?, username: String?): AppResult<User, AppError> = error("unused")
    override suspend fun follow(userId: String): AppResult<FollowState, AppError> = error("unused")
    override suspend fun unfollow(userId: String): AppResult<FollowState, AppError> = error("unused")
    override suspend fun fetchFollowRequests(cursor: PageCursor): AppResult<PagedResult<User>, AppError> =
        AppResult.success(PagedResult(requests.toPersistentList(), nextCursor = null, hasMore = false))
    override suspend fun manageFollower(userId: String, action: FollowerAction): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun fetchFollowers(userId: String, cursor: PageCursor): AppResult<PagedResult<User>, AppError> = error("unused")
    override suspend fun fetchFollowing(userId: String, cursor: PageCursor): AppResult<PagedResult<User>, AppError> = error("unused")
    override suspend fun updateProfile(
        fullName: String?,
        nickname: String?,
        bio: String?,
        socialLinks: List<SocialLinkInput>?,
        avatarUrl: String?,
    ): EmptyResult<AppError> = error("unused")
    override suspend fun checkUsernameAvailable(username: String): AppResult<Boolean, AppError> = error("unused")
    override suspend fun updateUsername(username: String): EmptyResult<AppError> = error("unused")
    override suspend fun updateEmail(email: String): EmptyResult<AppError> = error("unused")
    override suspend fun updatePhone(phone: String): EmptyResult<AppError> = error("unused")
    override suspend fun uploadProfilePhoto(localPath: String): AppResult<String, AppError> = error("unused")
    override suspend fun requestAccountControlNotify(): EmptyResult<AppError> = error("unused")
}

private fun sampleUser(id: String, username: String) = User.EMPTY.copy(
    id = id,
    username = username,
    fullName = username.replaceFirstChar { it.uppercase() },
)

private fun notification(id: String) = AppNotification(
    id = id,
    createdAt = Instant.fromEpochMilliseconds(0),
    isRead = false,
    kind = NotificationKind.System,
    actorUserId = null,
    actorUsername = null,
    actorAvatarUrl = null,
    postId = null,
    storyId = null,
    conversationId = null,
    title = id,
    body = "Notification $id",
    actors = listOf(NotificationActor("a1", "Alex", "alex", null)),
)
