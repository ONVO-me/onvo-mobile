package me.onvo.presentation.feature.settings

import androidx.lifecycle.viewModelScope
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.common.PageCursor
import me.onvo.domain.common.PagedResult
import me.onvo.domain.events.DefaultAppEvents
import me.onvo.domain.feature.auth.AuthState
import me.onvo.domain.feature.auth.AuthStrategy
import me.onvo.domain.feature.auth.LoginCandidate
import me.onvo.domain.feature.auth.SignupPayload
import me.onvo.domain.feature.media.UploadPurpose
import me.onvo.domain.feature.media.UploadedMedia
import me.onvo.domain.feature.profile.CurrentUser
import me.onvo.domain.feature.profile.User
import me.onvo.domain.feature.profile.UserPermissions
import me.onvo.domain.feature.profile.UserSettings
import me.onvo.domain.repository.AccountControls
import me.onvo.domain.repository.AccountDeletionType
import me.onvo.domain.repository.AppStatus
import me.onvo.domain.repository.AuthRepository
import me.onvo.domain.repository.BlockedRow
import me.onvo.domain.repository.BlockingRepository
import me.onvo.domain.repository.DailyWindow
import me.onvo.domain.repository.DeviceSession
import me.onvo.domain.repository.EmailStatus
import me.onvo.domain.repository.FollowState
import me.onvo.domain.repository.FollowerAction
import me.onvo.domain.repository.InboxPrefs
import me.onvo.domain.repository.LanguageRepository
import me.onvo.domain.repository.LinkCard
import me.onvo.domain.repository.MediaRepository
import me.onvo.domain.repository.NotificationPrefs
import me.onvo.domain.repository.ProfileLinkItem
import me.onvo.domain.repository.SafetySettings
import me.onvo.domain.repository.ScheduleType
import me.onvo.domain.repository.SettingsAccountInfo
import me.onvo.domain.repository.SettingsInfo
import me.onvo.domain.repository.SettingsRepository
import me.onvo.domain.repository.SocialLinkInput
import me.onvo.domain.repository.StatusRepository
import me.onvo.domain.repository.StatusUser
import me.onvo.domain.repository.ThemeRepository
import me.onvo.domain.repository.UserRepository
import me.onvo.domain.settings.LanguagePreference
import me.onvo.domain.settings.ThemePreference

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsFeatureViewModelsTest {
    private val testDispatcher = StandardTestDispatcher()
    private val dispatchers = FeatureTestDispatchers(testDispatcher)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun settingsPrefsDoesNotPostOnInitialLoadAndHandlesTogglesAndRollback() = runTest(testDispatcher) {
        var inboxPosts = 0
        var notifPosts = 0
        var safetyPosts = 0
        var failNextNotif = false
        val settingsRepo =
            StubSettingsRepository(
                info =
                    SettingsInfo(
                        user = SettingsAccountInfo(id = "42", username = "nora"),
                        privacyStatus = "private",
                        safety = SafetySettings(profanityFilter = true, privateAccount = true),
                        inbox = InboxPrefs(stopAll = true),
                        notifications = NotificationPrefs(notifyNewLike = false),
                    ),
                onUpdate = { _, _, _ ->
                    safetyPosts++
                    AppResult.success(Unit)
                },
                onSetInbox = {
                    inboxPosts++
                    AppResult.success(Unit)
                },
                onSetNotifications = {
                    notifPosts++
                    if (failNextNotif) AppResult.failure(AppError.Network.NoConnection()) else AppResult.success(Unit)
                },
            )
        val statusRepo = StubStatusRepository()
        val events = DefaultAppEvents()
        val vm = SettingsPrefsViewModel(settingsRepo, StubAuthRepository(), statusRepo, events, dispatchers)
        try {
            // Bug #11: initial load must NEVER trigger any POST
            vm.load()
            advanceUntilIdle()
            assertEquals(0, inboxPosts)
            assertEquals(0, notifPosts)
            assertEquals(0, safetyPosts)
            assertTrue(vm.state.value.privateAccount)
            assertTrue(vm.state.value.inbox.stopAll)
            assertFalse(vm.state.value.notifications.notifyNewLike)

            // Switching from private -> public resets pending follow request count
            vm.setPrivate(false)
            advanceUntilIdle()
            assertFalse(vm.state.value.privateAccount)
            assertEquals(0, statusRepo.lastRequestCount)

            // Explicit user toggle fires POST
            vm.toggleInbox { it.copy(stopAll = false) }
            advanceUntilIdle()
            assertEquals(1, inboxPosts)
            assertFalse(vm.state.value.inbox.stopAll)

            // Failed notification toggle rolls back cleanly
            failNextNotif = true
            vm.toggleNotification { it.copy(notifyNewLike = true) }
            advanceUntilIdle()
            assertEquals(1, notifPosts)
            assertFalse(vm.state.value.notifications.notifyNewLike)
            assertTrue(vm.effect.first() is SettingsPrefsEffect.Error)
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test
    fun editProfileCapsBioDetectsLinkTitleChangeAndUploadsAvatarWithAvatarPurpose() = runTest(testDispatcher) {
        var uploadedPurpose: UploadPurpose? = null
        var savedUploadId: String? = null
        var savedCountry: String? = null
        var savedLinks: List<SocialLinkInput>? = null

        val settingsRepo =
            StubSettingsRepository(
                info =
                    SettingsInfo(
                        user =
                            SettingsAccountInfo(
                                id = "42",
                                displayName = "Nora",
                                givenName = "N",
                                bio = "Hi",
                                country = "SA",
                            ),
                        links = listOf(ProfileLinkItem(id = "1", type = "gh", url = "nora", title = "Work")),
                    ),
            )
        val userRepo =
            StubUserRepository(
                onUpdateProfile = { _, _, _, links, _, country, uploadId ->
                    savedLinks = links
                    savedCountry = country
                    savedUploadId = uploadId
                    AppResult.success(Unit)
                },
            )
        val mediaRepo =
            StubMediaRepository(
                onUploadBytes = { _, purpose ->
                    uploadedPurpose = purpose
                    AppResult.success(
                        UploadedMedia(
                            mediaType = "image",
                            mediaUrl = "https://cdn.onvo.me/avatars/new.jpg",
                            mediaUploadId = "file-avatar-99",
                        ),
                    )
                },
            )
        val statusRepo = StubStatusRepository()
        val vm = EditProfileViewModel(settingsRepo, userRepo, mediaRepo, statusRepo, dispatchers)
        try {
            vm.prefillAndLoad()
            advanceUntilIdle()
            assertFalse(vm.state.value.isDirty)

            // Bug #12: editing link title alone must make form dirty
            val rowId = vm.state.value.links.first().rowId
            vm.updateLinkTitle(rowId, "Open Source")
            assertTrue(vm.state.value.isDirty)

            // Bio hard-capped at 280 chars
            vm.onBioChanged("x".repeat(310))
            assertEquals(280, vm.state.value.bio.length)

            vm.onCountryChanged("Egypt")
            vm.onAvatarCropped(byteArrayOf(1, 2, 3))
            vm.save()
            advanceUntilIdle()

            assertEquals(UploadPurpose.Avatar, uploadedPurpose)
            assertEquals("file-avatar-99", savedUploadId)
            assertEquals("Egypt", savedCountry)
            assertEquals("Open Source", savedLinks?.first()?.title)
            assertEquals(EditProfileEffect.Saved, vm.effect.first())
            assertFalse(vm.state.value.isDirty)
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test
    fun accountViewModelFixesGenderRevertSaveBug() = runTest(testDispatcher) {
        val savedGenders = mutableListOf<String>()
        val settingsRepo =
            StubSettingsRepository(
                info = SettingsInfo(user = SettingsAccountInfo(id = "42", username = "nora", gender = "")),
            )
        val controls =
            StubAccountControls(
                onSaveGender = { value ->
                    savedGenders += value
                    AppResult.success(Unit)
                },
            )
        val vm = AccountViewModel(
            settingsRepository = settingsRepo,
            accountControls = controls,
            authRepository = StubAuthRepository(),
            statusRepository = StubStatusRepository(),
            appEvents = DefaultAppEvents(),
            dispatchers = dispatchers,
        )
        try {
            vm.load()
            advanceUntilIdle()
            vm.selectGender("female")
            advanceUntilIdle()
            // Bug #13: reverting back to initial "" MUST still save
            vm.selectGender("")
            advanceUntilIdle()
            assertEquals(listOf("female", ""), savedGenders)
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test
    fun blockedAccountsIncludesGuestsAndRollsBackFailedUnblock() = runTest(testDispatcher) {
        val guestRow = BlockedRow(id = "m1", targetUserId = null, isGuest = true, targetLabel = "ONVO Guest", targetHandle = "#a1b2c3")
        val userRow = BlockedRow(id = "m2", targetUserId = "99", isGuest = false, targetLabel = "Sam", targetHandle = "@sam")
        var failUnblock = false
        val blockingRepo =
            StubBlockingRepository(
                rows = listOf(guestRow, userRow),
                onUnblockRow = {
                    if (failUnblock) AppResult.failure(AppError.Network.NoConnection()) else AppResult.success(Unit)
                },
            )
        val vm = BlockedAccountsViewModel(blockingRepo, dispatchers)
        try {
            vm.load()
            advanceUntilIdle()
            assertEquals(2, vm.state.value.rows.size)
            assertTrue(vm.state.value.rows[0].isGuest)

            failUnblock = true
            vm.unblock(guestRow)
            advanceUntilIdle()
            assertEquals(listOf(guestRow, userRow), vm.state.value.rows)
            assertTrue(vm.effect.first() is BlockedAccountsEffect.Error)

            failUnblock = false
            vm.unblock(guestRow)
            advanceUntilIdle()
            assertEquals(listOf(userRow), vm.state.value.rows)
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test
    fun sessionsRevokesRemoteDeviceAndSignsOutCurrentDevice() = runTest(testDispatcher) {
        val remote =
            DeviceSession(
                id = "d1",
                model = "iPhone 16",
                platform = "ios",
                lastSeen = "2026-06-15T10:00:00Z",
                current = false,
                ipAddress = "1.2.3.4",
            )
        val current = DeviceSession(id = "d2", model = "Pixel 9", platform = "android", lastSeen = "2026-06-15T11:00:00Z", current = true)
        val revokedIds = mutableListOf<String>()
        var loggedOut = false
        val controls =
            StubAccountControls(
                devices = listOf(remote, current),
                onRevoke = { id ->
                    revokedIds += id
                    AppResult.success(Unit)
                },
            )
        val authRepo = StubAuthRepository(onLogout = { loggedOut = true })
        val vm = SessionsViewModel(controls, authRepo, StubStatusRepository(), DefaultAppEvents(), dispatchers)
        try {
            vm.load()
            advanceUntilIdle()
            assertEquals(2, vm.state.value.devices.size)

            vm.revoke(remote)
            advanceUntilIdle()
            assertEquals(listOf("d1"), revokedIds)
            assertEquals(listOf(current), vm.state.value.devices)

            vm.revoke(current)
            advanceUntilIdle()
            assertTrue(loggedOut)
            assertEquals(SessionsEffect.SignedOut, vm.effect.first())
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test
    fun appearanceSyncsThemeAndLanguageLocallyAndRemotely() = runTest(testDispatcher) {
        var remoteTheme: String? = null
        var remoteLang: String? = null
        val themeRepo = StubThemeRepository()
        val langRepo = StubLanguageRepository()
        val settingsRepo =
            StubSettingsRepository(
                onSetTheme = {
                    remoteTheme = it
                    AppResult.success(Unit)
                },
                onSetLanguage = {
                    remoteLang = it
                    AppResult.success(Unit)
                },
            )
        val vm = AppearanceViewModel(themeRepo, langRepo, settingsRepo, dispatchers)
        try {
            vm.setTheme(ThemePreference.Dark)
            vm.setLanguage(LanguagePreference.Arabic)
            advanceUntilIdle()
            assertEquals(ThemePreference.Dark, themeRepo.current.value)
            assertEquals("dark", remoteTheme)
            assertEquals(LanguagePreference.Arabic, langRepo.current.value)
            assertEquals("ar", remoteLang)
        } finally {
            vm.viewModelScope.cancel()
        }
    }
}

private class FeatureTestDispatchers(private val dispatcher: CoroutineDispatcher) : DispatcherProvider {
    override val main: CoroutineDispatcher = dispatcher
    override val io: CoroutineDispatcher = dispatcher
    override val default: CoroutineDispatcher = dispatcher
    override val unconfined: CoroutineDispatcher = dispatcher
}

private class StubSettingsRepository(
    private val info: SettingsInfo = SettingsInfo(user = SettingsAccountInfo(id = "1")),
    private val onUpdate: suspend (String, String, Boolean) -> EmptyResult<AppError> = { _, _, _ -> AppResult.success(Unit) },
    private val onSetInbox: suspend (InboxPrefs) -> EmptyResult<AppError> = { AppResult.success(Unit) },
    private val onSetNotifications: suspend (NotificationPrefs) -> EmptyResult<AppError> = { AppResult.success(Unit) },
    private val onSetTheme: suspend (String) -> EmptyResult<AppError> = { AppResult.success(Unit) },
    private val onSetLanguage: suspend (String) -> EmptyResult<AppError> = { AppResult.success(Unit) },
) : SettingsRepository {
    override suspend fun fetch(): AppResult<UserSettings, AppError> = error("unused")

    override suspend fun update(section: String, key: String, value: Boolean): EmptyResult<AppError> = onUpdate(section, key, value)

    override suspend fun changePassword(current: String, new: String): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun deleteAccount(type: AccountDeletionType): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun fetchSafety(): AppResult<SafetySettings, AppError> = AppResult.success(info.safety)

    override suspend fun fetchInboxPrefs(): AppResult<InboxPrefs, AppError> = AppResult.success(info.inbox)

    override suspend fun fetchNotificationPrefs(): AppResult<NotificationPrefs, AppError> = AppResult.success(info.notifications)

    override suspend fun fetchSettingsInfo(): AppResult<SettingsInfo, AppError> = AppResult.success(info)

    override suspend fun setTheme(theme: String): EmptyResult<AppError> = onSetTheme(theme)

    override suspend fun setLanguage(language: String): EmptyResult<AppError> = onSetLanguage(language)

    override suspend fun setInbox(inbox: InboxPrefs): EmptyResult<AppError> = onSetInbox(inbox)

    override suspend fun setNotifications(notifications: NotificationPrefs): EmptyResult<AppError> = onSetNotifications(notifications)
}

private class StubStatusRepository : StatusRepository {
    private val _status = MutableStateFlow<AppStatus?>(AppStatus(user = StatusUser(id = "42", username = "nora")))
    override val status: StateFlow<AppStatus?> = _status
    var lastRequestCount: Int? = null

    override suspend fun refresh(): AppResult<AppStatus, AppError> = AppResult.success(_status.value!!)

    override fun markNotificationsSeen() = Unit

    override fun markInboxAnswered() = Unit

    override fun updateRequestCount(n: Int) {
        lastRequestCount = n
    }

    override suspend fun markWebviewSeen(id: String): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun markDialogSeen(id: String): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun resendVerificationEmail(): EmptyResult<AppError> = AppResult.success(Unit)

    override fun clear() {
        _status.value = null
    }
}

private class StubAuthRepository(
    private val onLogout: () -> Unit = {},
) : AuthRepository {
    override val authState: StateFlow<AuthState> = MutableStateFlow(AuthState.Anonymous)

    override suspend fun isUserRegistered(identifier: String): AppResult<Boolean, AppError> = error("unused")

    override suspend fun lookupIdentifier(identifier: String): AppResult<LoginCandidate, AppError> = error("unused")

    override suspend fun login(strategy: AuthStrategy): AppResult<CurrentUser, AppError> = error("unused")

    override suspend fun loginWithApple(): AppResult<CurrentUser, AppError> = error("unused")

    override suspend fun signup(payload: SignupPayload): AppResult<CurrentUser, AppError> = error("unused")

    override suspend fun logout(): EmptyResult<AppError> {
        onLogout()
        return AppResult.success(Unit)
    }

    override suspend fun requestPasswordReset(identifier: String): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun submitResetCode(code: String): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun changePassword(newPassword: String): EmptyResult<AppError> = AppResult.success(Unit)
}

private class StubUserRepository(
    private val onUpdateProfile: suspend (
        String?,
        String?,
        String?,
        List<SocialLinkInput>?,
        String?,
        String?,
        String?,
    ) -> EmptyResult<AppError> = { _, _, _, _, _, _, _ -> AppResult.success(Unit) },
) : UserRepository {
    override val currentUser: Flow<CurrentUser?> = flowOf(null)

    override suspend fun fetchCurrentUser(): AppResult<CurrentUser, AppError> =
        AppResult.success(
            CurrentUser(
                user = User.EMPTY,
                email = "nora@onvo.me",
                phone = null,
                permissions = UserPermissions(true, true, false, false),
                settings = UserSettings(false, false, true, null, false, true, true, true, true, true, true),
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
    ): EmptyResult<AppError> = onUpdateProfile(fullName, nickname, bio, socialLinks, avatarUrl, null, null)

    override suspend fun updateProfile(
        fullName: String?,
        nickname: String?,
        bio: String?,
        socialLinks: List<SocialLinkInput>?,
        avatarUrl: String?,
        country: String?,
        avatarUploadId: String?,
    ): EmptyResult<AppError> = onUpdateProfile(fullName, nickname, bio, socialLinks, avatarUrl, country, avatarUploadId)

    override suspend fun checkUsernameAvailable(username: String): AppResult<Boolean, AppError> = AppResult.success(true)

    override suspend fun updateUsername(username: String): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun updateEmail(email: String): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun updatePhone(phone: String): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun uploadProfilePhoto(localPath: String): AppResult<String, AppError> = error("unused")

    override suspend fun requestAccountControlNotify(): EmptyResult<AppError> = AppResult.success(Unit)
}

private class StubMediaRepository(
    private val onUploadBytes: suspend (ByteArray, UploadPurpose) -> AppResult<UploadedMedia, AppError>,
) : MediaRepository {
    override suspend fun uploadImage(localPath: String): AppResult<String, AppError> = error("unused")

    override suspend fun uploadImage(
        bytes: ByteArray,
        purpose: UploadPurpose,
        forReply: Boolean,
    ): AppResult<UploadedMedia, AppError> = onUploadBytes(bytes, purpose)
}

private class StubAccountControls(
    private val devices: List<DeviceSession> = emptyList(),
    private val onRevoke: suspend (String) -> EmptyResult<AppError> = { AppResult.success(Unit) },
    private val onSaveGender: suspend (String) -> EmptyResult<AppError> = { AppResult.success(Unit) },
) : AccountControls {
    override suspend fun emailStatus(): AppResult<EmailStatus, AppError> = AppResult.success(EmailStatus(null, false))

    override suspend fun resendVerification(): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun devices(): AppResult<List<DeviceSession>, AppError> = AppResult.success(devices)

    override suspend fun revoke(id: String): EmptyResult<AppError> = onRevoke(id)

    override suspend fun blockedWords(): AppResult<List<String>, AppError> = AppResult.success(emptyList())

    override suspend fun saveBlockedWords(words: List<String>): AppResult<List<String>, AppError> = AppResult.success(words)

    override suspend fun linkCard(): AppResult<LinkCard, AppError> = AppResult.success(LinkCard("", ""))

    override suspend fun saveLinkCard(card: LinkCard): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun gender(): AppResult<String, AppError> = AppResult.success("")

    override suspend fun saveGender(value: String): EmptyResult<AppError> = onSaveGender(value)

    override suspend fun schedules(type: ScheduleType): AppResult<List<DailyWindow>, AppError> = AppResult.success(emptyList())

    override suspend fun addHours(type: ScheduleType, start: String, end: String): AppResult<String, AppError> = AppResult.success("1")

    override suspend fun removeHours(id: String): EmptyResult<AppError> = AppResult.success(Unit)
}

private class StubBlockingRepository(
    private val rows: List<BlockedRow>,
    private val onUnblockRow: suspend (String) -> EmptyResult<AppError>,
) : BlockingRepository {
    override suspend fun fetchBlocked(): AppResult<ImmutableList<User>, AppError> = AppResult.success(persistentListOf())

    override suspend fun fetchBlockedRows(): AppResult<List<BlockedRow>, AppError> = AppResult.success(rows)

    override suspend fun unblockRow(rowId: String): EmptyResult<AppError> = onUnblockRow(rowId)

    override suspend fun block(userId: String): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun unblock(userId: String): EmptyResult<AppError> = AppResult.success(Unit)
}

private class StubThemeRepository : ThemeRepository {
    override val current = MutableStateFlow(ThemePreference.System)

    override suspend fun set(theme: ThemePreference) {
        current.value = theme
    }
}

private class StubLanguageRepository : LanguageRepository {
    override val current = MutableStateFlow(LanguagePreference.English)

    override suspend fun set(language: LanguagePreference) {
        current.value = language
    }
}
