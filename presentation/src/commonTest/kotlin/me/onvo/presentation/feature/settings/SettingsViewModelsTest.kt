package me.onvo.presentation.feature.settings

import androidx.lifecycle.viewModelScope
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.common.PageCursor
import me.onvo.domain.common.PagedResult
import me.onvo.domain.feature.profile.CurrentUser
import me.onvo.domain.feature.profile.User
import me.onvo.domain.feature.profile.UserPermissions
import me.onvo.domain.feature.profile.UserSettings
import me.onvo.domain.repository.AccountControls
import me.onvo.domain.repository.AccountDeletionType
import me.onvo.domain.repository.DailyWindow
import me.onvo.domain.repository.DeviceSession
import me.onvo.domain.repository.EmailStatus
import me.onvo.domain.repository.FollowState
import me.onvo.domain.repository.FollowerAction
import me.onvo.domain.repository.InboxPrefs
import me.onvo.domain.repository.LinkCard
import me.onvo.domain.repository.NotificationPrefs
import me.onvo.domain.repository.SafetySettings
import me.onvo.domain.repository.ScheduleType
import me.onvo.domain.repository.SettingsRepository
import me.onvo.domain.repository.SocialLinkInput
import me.onvo.domain.repository.UserRepository

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelsTest {
    private val testDispatcher = StandardTestDispatcher()
    private val dispatchers = TestDispatchers(testDispatcher)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun editFieldDebouncesUsernameCheckBy300msAndCancelsStaleChecks() = runTest(testDispatcher) {
        val checked = mutableListOf<String>()
        var savedUsername: String? = null
        val userRepo =
            FakeUserRepository(
                onCheckUsername = { name ->
                    checked += name
                    AppResult.success(name != "taken")
                },
                onUpdateUsername = { name ->
                    savedUsername = name
                    AppResult.success(Unit)
                },
            )
        val vm = EditFieldViewModel(userRepo, dispatchers, debounceMs = 300L)
        try {
            vm.init(AccountField.Username, "oldname")
            vm.onValueChanged("ta")
            advanceTimeBy(150L)
            vm.onValueChanged("taken")
            advanceTimeBy(299L)
            assertTrue(checked.isEmpty(), "Should not fire before 300 ms debounce")
            advanceTimeBy(1L)
            runCurrent()
            assertEquals(listOf("taken"), checked)
            assertEquals(false, vm.state.value.available)
            assertFalse(vm.state.value.canSave)

            vm.onValueChanged("fresh")
            advanceTimeBy(300L)
            runCurrent()
            assertEquals(listOf("taken", "fresh"), checked)
            assertEquals(true, vm.state.value.available)
            assertTrue(vm.state.value.canSave)

            vm.save()
            advanceUntilIdle()
            assertEquals("fresh", savedUsername)
            assertEquals(EditFieldEffect.Saved("fresh"), vm.effect.first())
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test
    fun changePasswordValidatesLengthMismatchAndCallsRepository() = runTest(testDispatcher) {
        var calls = 0
        val settingsRepo =
            FakeSettingsRepository(
                onChangePassword = { _, _ ->
                    calls++
                    AppResult.success(Unit)
                },
            )
        val vm = ChangePasswordViewModel(settingsRepo, dispatchers)
        try {
            vm.onCurrentChanged("oldpass123")
            vm.onNewPasswordChanged("short")
            vm.onConfirmChanged("short")
            vm.submit()
            advanceUntilIdle()
            assertEquals(ChangePasswordEffect.ValidationTooShort, vm.effect.first())
            assertEquals(0, calls)

            vm.onNewPasswordChanged("newpass123")
            vm.onConfirmChanged("different123")
            vm.submit()
            advanceUntilIdle()
            assertEquals(ChangePasswordEffect.ValidationMismatch, vm.effect.first())
            assertEquals(0, calls)

            vm.onConfirmChanged("newpass123")
            vm.submit()
            advanceUntilIdle()
            assertEquals(ChangePasswordEffect.Success, vm.effect.first())
            assertEquals(1, calls)
            assertEquals("", vm.state.value.newPassword)
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test
    fun blockedWordsOptimisticAddAndRollbackOnFailure() = runTest(testDispatcher) {
        var failNext = false
        val controls =
            FakeAccountControls(
                initialBlockedWords = listOf("bad"),
                onSaveBlockedWords = { words ->
                    if (failNext) {
                        AppResult.failure(AppError.Network.NoConnection())
                    } else {
                        AppResult.success(words)
                    }
                },
            )
        val vm = BlockedWordsViewModel(controls, dispatchers)
        try {
            vm.load()
            advanceUntilIdle()
            assertEquals(listOf("bad"), vm.state.value.words)

            vm.onDraftChanged("  Spam ")
            vm.add()
            advanceUntilIdle()
            assertEquals(listOf("bad", "spam"), vm.state.value.words)
            assertEquals("", vm.state.value.draft)

            failNext = true
            vm.remove("bad")
            advanceUntilIdle()
            assertEquals(listOf("bad", "spam"), vm.state.value.words)
            assertTrue(vm.effect.first() is BlockedWordsEffect.Error)
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test
    fun scheduleViewModelDisplaysLocalTimesAndPersistsUtc() = runTest(testDispatcher) {
        var postedStartUtc: String? = null
        var postedEndUtc: String? = null
        var removedId: String? = null
        val controls =
            FakeAccountControls(
                initialSchedules = listOf(DailyWindow(id = "1", start = "19:00", end = "04:00")),
                onAddSchedule = { _, start, end ->
                    postedStartUtc = start
                    postedEndUtc = end
                    AppResult.success("2")
                },
                onRemoveSchedule = { id ->
                    removedId = id
                    AppResult.success(Unit)
                },
            )
        // UTC+3 offset (+180 min)
        val vm = ScheduleViewModel(controls, dispatchers, offsetMinutesProvider = { 180 })
        try {
            vm.load(ScheduleType.Quiet)
            advanceUntilIdle()
            assertEquals("UTC+03:00", vm.state.value.timeZoneLabel)
            assertEquals(1, vm.state.value.windows.size)
            assertEquals("22:00", vm.state.value.windows[0].startLocal)
            assertEquals("07:00", vm.state.value.windows[0].endLocal)
            // Default 22:00-07:00 duplicates existing window -> cannot add
            assertFalse(vm.state.value.canAdd)

            vm.onStartChanged(23, 30)
            vm.onEndChanged(6, 0)
            assertTrue(vm.state.value.canAdd)
            vm.add()
            advanceUntilIdle()
            assertEquals("20:30", postedStartUtc)
            assertEquals("03:00", postedEndUtc)
            assertEquals(2, vm.state.value.windows.size)

            vm.remove("1")
            advanceUntilIdle()
            assertEquals("1", removedId)
            assertEquals(1, vm.state.value.windows.size)
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test
    fun ogLinkCardViewModelClampsWideGamutAndSaves() = runTest(testDispatcher) {
        var savedCard: LinkCard? = null
        val controls =
            FakeAccountControls(
                initialLinkCard = LinkCard(accent = "#34c759", tagline = "Hello"),
                onSaveLinkCard = { card ->
                    savedCard = card
                    AppResult.success(Unit)
                },
            )
        val vm = OgLinkCardViewModel(controls, dispatchers)
        try {
            vm.load()
            advanceUntilIdle()
            assertEquals("#34C759", vm.state.value.accentHex)
            assertEquals("Hello", vm.state.value.tagline)

            vm.selectFloatRgb(red = 1.25f, green = -0.1f, blue = 0.0f)
            assertEquals("#FF0000", vm.state.value.accentHex)

            vm.onTaglineChanged("  Ask me anything  ")
            vm.save()
            advanceUntilIdle()
            assertEquals(LinkCard(accent = "#FF0000", tagline = "Ask me anything"), savedCard)
            assertEquals(OgLinkCardEffect.Saved, vm.effect.first())
        } finally {
            vm.viewModelScope.cancel()
        }
    }
}

private class TestDispatchers(private val dispatcher: CoroutineDispatcher) : DispatcherProvider {
    override val main: CoroutineDispatcher = dispatcher
    override val io: CoroutineDispatcher = dispatcher
    override val default: CoroutineDispatcher = dispatcher
    override val unconfined: CoroutineDispatcher = dispatcher
}

private class FakeUserRepository(
    private val onCheckUsername: suspend (String) -> AppResult<Boolean, AppError> = { AppResult.success(true) },
    private val onUpdateUsername: suspend (String) -> EmptyResult<AppError> = { AppResult.success(Unit) },
    private val onUpdateEmail: suspend (String) -> EmptyResult<AppError> = { AppResult.success(Unit) },
    private val onUpdatePhone: suspend (String) -> EmptyResult<AppError> = { AppResult.success(Unit) },
) : UserRepository {
    override val currentUser: Flow<CurrentUser?> = flowOf(null)

    override suspend fun fetchCurrentUser(): AppResult<CurrentUser, AppError> =
        AppResult.success(
            CurrentUser(
                user = User.EMPTY,
                email = "test@onvo.me",
                phone = null,
                permissions =
                    UserPermissions(
                        canPostStory = true,
                        canSendAnonymousReply = true,
                        canExtendMedia = false,
                        isPlusSubscriber = false,
                    ),
                settings =
                    UserSettings(
                        onlyRegisteredCanMessage = false,
                        onlyVerifiedCanMessage = false,
                        filterProfanity = true,
                        countryFilter = null,
                        hideStoryViews = false,
                        notifyOnNewQuestion = true,
                        notifyOnFollower = true,
                        notifyOnReply = true,
                        notifyOnRecommendation = true,
                        notifyOnStoryLike = true,
                        notifyOnStoryView = true,
                    ),
            ),
        )

    override suspend fun fetchUser(id: String?, username: String?): AppResult<User, AppError> = error("unused")

    override suspend fun follow(userId: String): AppResult<FollowState, AppError> = error("unused")

    override suspend fun unfollow(userId: String): AppResult<FollowState, AppError> = error("unused")

    override suspend fun fetchFollowRequests(cursor: PageCursor): AppResult<PagedResult<User>, AppError> = error("unused")

    override suspend fun manageFollower(userId: String, action: FollowerAction): EmptyResult<AppError> = error("unused")

    override suspend fun fetchFollowers(userId: String, cursor: PageCursor): AppResult<PagedResult<User>, AppError> = error("unused")

    override suspend fun fetchFollowing(userId: String, cursor: PageCursor): AppResult<PagedResult<User>, AppError> = error("unused")

    override suspend fun updateProfile(
        fullName: String?,
        nickname: String?,
        bio: String?,
        socialLinks: List<SocialLinkInput>?,
        avatarUrl: String?,
    ): EmptyResult<AppError> = error("unused")

    override suspend fun checkUsernameAvailable(username: String): AppResult<Boolean, AppError> = onCheckUsername(username)

    override suspend fun updateUsername(username: String): EmptyResult<AppError> = onUpdateUsername(username)

    override suspend fun updateEmail(email: String): EmptyResult<AppError> = onUpdateEmail(email)

    override suspend fun updatePhone(phone: String): EmptyResult<AppError> = onUpdatePhone(phone)

    override suspend fun uploadProfilePhoto(localPath: String): AppResult<String, AppError> = error("unused")

    override suspend fun requestAccountControlNotify(): EmptyResult<AppError> = error("unused")
}

private class FakeSettingsRepository(
    private val onChangePassword: suspend (String, String) -> EmptyResult<AppError> = { _, _ -> AppResult.success(Unit) },
) : SettingsRepository {
    override suspend fun fetch(): AppResult<UserSettings, AppError> = error("unused")

    override suspend fun update(section: String, key: String, value: Boolean): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun changePassword(current: String, new: String): EmptyResult<AppError> = onChangePassword(current, new)

    override suspend fun deleteAccount(type: AccountDeletionType): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun fetchSafety(): AppResult<SafetySettings, AppError> = AppResult.success(SafetySettings())

    override suspend fun fetchInboxPrefs(): AppResult<InboxPrefs, AppError> = AppResult.success(InboxPrefs())

    override suspend fun fetchNotificationPrefs(): AppResult<NotificationPrefs, AppError> = AppResult.success(NotificationPrefs())
}

private class FakeAccountControls(
    private val initialBlockedWords: List<String> = emptyList(),
    private val onSaveBlockedWords: suspend (List<String>) -> AppResult<List<String>, AppError> = { AppResult.success(it) },
    private val initialLinkCard: LinkCard = LinkCard(accent = "", tagline = ""),
    private val onSaveLinkCard: suspend (LinkCard) -> EmptyResult<AppError> = { AppResult.success(Unit) },
    private val initialSchedules: List<DailyWindow> = emptyList(),
    private val onAddSchedule: suspend (ScheduleType, String, String) -> AppResult<String, AppError> = { _, _, _ ->
        AppResult.success("1")
    },
    private val onRemoveSchedule: suspend (String) -> EmptyResult<AppError> = { AppResult.success(Unit) },
) : AccountControls {
    override suspend fun emailStatus(): AppResult<EmailStatus, AppError> = AppResult.success(EmailStatus(null, false))

    override suspend fun resendVerification(): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun devices(): AppResult<List<DeviceSession>, AppError> = AppResult.success(emptyList())

    override suspend fun revoke(id: String): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun blockedWords(): AppResult<List<String>, AppError> = AppResult.success(initialBlockedWords)

    override suspend fun saveBlockedWords(words: List<String>): AppResult<List<String>, AppError> = onSaveBlockedWords(words)

    override suspend fun linkCard(): AppResult<LinkCard, AppError> = AppResult.success(initialLinkCard)

    override suspend fun saveLinkCard(card: LinkCard): EmptyResult<AppError> = onSaveLinkCard(card)

    override suspend fun gender(): AppResult<String, AppError> = AppResult.success("")

    override suspend fun saveGender(value: String): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun schedules(type: ScheduleType): AppResult<List<DailyWindow>, AppError> = AppResult.success(initialSchedules)

    override suspend fun addHours(type: ScheduleType, start: String, end: String): AppResult<String, AppError> =
        onAddSchedule(type, start, end)

    override suspend fun removeHours(id: String): EmptyResult<AppError> = onRemoveSchedule(id)
}
