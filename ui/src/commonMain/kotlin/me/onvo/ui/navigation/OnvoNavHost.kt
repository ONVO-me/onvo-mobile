package me.onvo.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import io.github.nativra.ui.ExperimentalNativraUiApi
import io.github.nativra.ui.navigation.AdaptiveScaffold
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import me.onvo.domain.events.AppEvent
import me.onvo.domain.events.AppEvents
import me.onvo.domain.feature.auth.AuthState
import me.onvo.domain.feature.profile.User
import me.onvo.domain.feature.stories.Story
import me.onvo.domain.navigation.DeepLinkParser
import me.onvo.domain.navigation.PendingDeepLinks
import me.onvo.domain.repository.AuthRepository
import me.onvo.domain.repository.ReportTarget
import me.onvo.domain.repository.ScheduleType
import me.onvo.domain.repository.StatusRepository
import me.onvo.platform.push.PushHandler
import me.onvo.platform.system.DeepLinkHandler
import me.onvo.platform.system.InAppBrowser
import me.onvo.ui.common.LocalMentionNavigator
import me.onvo.ui.feature.auth.AuthRoot
import me.onvo.ui.feature.compose.AskComposer
import me.onvo.ui.feature.compose.ComposeSheet
import me.onvo.ui.feature.dms.DirectMessagesRoot
import me.onvo.ui.feature.dms.DirectThreadRoot
import me.onvo.ui.feature.home.BookmarksRoot
import me.onvo.ui.feature.home.TimelineRoot
import me.onvo.ui.feature.home.detail.ThreadDetailRoot
import me.onvo.ui.feature.messages.InboxRoot
import me.onvo.ui.feature.notifications.NotificationsRoot
import me.onvo.ui.feature.premium.PremiumRoot
import me.onvo.ui.feature.profile.FollowList
import me.onvo.ui.feature.profile.MyCommentsRoot
import me.onvo.ui.feature.profile.ProfileRoot
import me.onvo.ui.feature.qr.OnvoLinkRoot
import me.onvo.ui.feature.search.CategoryFeedRoot
import me.onvo.ui.feature.search.DiscoverRoot
import me.onvo.ui.feature.settings.AppearanceSettingsRoot
import me.onvo.ui.feature.settings.BlockedAccountsRoot
import me.onvo.ui.feature.settings.BlockedWordsRoot
import me.onvo.ui.feature.settings.EmailEditRoot
import me.onvo.ui.feature.settings.InboxRulesRoot
import me.onvo.ui.feature.settings.NotificationPrefsRoot
import me.onvo.ui.feature.settings.OgLinkCardRoot
import me.onvo.ui.feature.settings.PasswordEditRoot
import me.onvo.ui.feature.settings.PhoneEditRoot
import me.onvo.ui.feature.settings.ProfileEditRoot
import me.onvo.ui.feature.settings.SafetyRoot
import me.onvo.ui.feature.settings.ScheduleRoot
import me.onvo.ui.feature.settings.SessionsRoot
import me.onvo.ui.feature.settings.SettingsRoot
import me.onvo.ui.feature.settings.UsernameEditRoot
import me.onvo.ui.feature.settings.YourAccountRoot
import me.onvo.ui.feature.share.ShareSheet
import me.onvo.ui.feature.share.ShareSheetKind
import me.onvo.ui.feature.social.ReportSheet
import me.onvo.ui.feature.stories.AddStorySheet
import me.onvo.ui.feature.stories.StoryDeepLinkRoot
import me.onvo.ui.theme.OnvoColor
import org.koin.compose.koinInject

private const val ONVO_WEB_BASE = "https://onvo.me"

/**
 * Root navigation host mirroring iOS `RootView.swift` + `AppShell.swift`:
 * - Minimum 1.6 s [LaunchSplashGate] (spinner after 1.2 s) -> crossfade to [SignedInShell] or [AuthRoot].
 * - Locale switching updates `OnvoLocaleProvider` without resetting navigation or ViewModel state.
 */
@Composable
fun OnvoNavHost(
    demoMode: Boolean = false,
    authRepository: AuthRepository = koinInject(),
    inAppBrowser: InAppBrowser = koinInject(),
) {
    val authState by authRepository.authState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    LaunchSplashGate(
        isRestoring = authState == AuthState.Refreshing,
        minSplashMs = if (demoMode) 0L else SplashTiming.MIN_SPLASH_MS,
    ) {
        SessionGate(
            state = authRepository.authState,
            signedOut = {
                AuthRoot(onOpenUrl = { url -> inAppBrowser.open(url) })
            },
            restoring = { failed ->
                SessionRestoreScreen(
                    failed = failed,
                    onRetry = { scope.launch { authRepository.restoreSession() } },
                )
            },
            signedIn = { state ->
                key(state.userId) {
                    SignedInShell(userId = state.userId, demoMode = demoMode)
                }
            },
        )
    }
}

private val modalEnterTransition: Map<String, Any> =
    NavDisplay.transitionSpec {
        slideInVertically(animationSpec = tween(durationMillis = 280)) { fullHeight -> fullHeight } togetherWith
            fadeOut(animationSpec = tween(durationMillis = 200))
    }

@OptIn(ExperimentalNativraUiApi::class)
@Composable
private fun SignedInShell(
    userId: String,
    demoMode: Boolean,
) {
    val topLevel = rememberSavedTopLevelBackStack(Timeline)
    val activeTab = OnvoTab.entries.firstOrNull { it.route == topLevel.topLevelKey } ?: OnvoTab.Timeline
    val currentRoute = topLevel.backStack.lastOrNull() ?: Timeline

    val statusRepository: StatusRepository = koinInject()
    val dismissStore: VerifyEmailDismissStore = koinInject()
    val pushHandler: PushHandler = koinInject()
    val deepLinkHandler: DeepLinkHandler = koinInject()
    val pendingDeepLinks: PendingDeepLinks = koinInject()
    val inAppBrowser: InAppBrowser = koinInject()
    val appEvents: AppEvents = koinInject()
    val authRepository: AuthRepository = koinInject()

    val status by statusRepository.status.collectAsStateWithLifecycle()
    val pendingLink by pendingDeepLinks.pending.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val homeReselectTicks = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }

    var verifyDismissed by remember(userId) { mutableStateOf(dismissStore.isDismissed(userId)) }
    var showAppearance by remember { mutableStateOf(false) }
    var showCompose by remember { mutableStateOf(false) }
    var pendingStoryId by remember { mutableStateOf<String?>(null) }
    var reportTarget by remember { mutableStateOf<Pair<String, ReportTarget>?>(null) }
    var shareProfileUser by remember { mutableStateOf<User?>(null) }
    var shareStory by remember { mutableStateOf<Story?>(null) }

    LaunchedEffect(userId) {
        statusRepository.refresh()
    }

    LaunchedEffect(appEvents, userId) {
        appEvents.events.collect { event ->
            when (event) {
                AppEvent.BadgesChanged,
                AppEvent.PlusStatusChanged,
                AppEvent.RelationshipChanged,
                -> statusRepository.refresh()
                else -> Unit
            }
        }
    }

    // Drain cold-start pending push/URL payloads and listen for live arrivals.
    LaunchedEffect(pushHandler, deepLinkHandler, pendingDeepLinks) {
        pushHandler.consumePendingNotification()?.let { push ->
            DeepLinkParser.parsePush(push.raw)?.let(pendingDeepLinks::offer)
        }
        deepLinkHandler.consumePendingUrl()?.let { url ->
            DeepLinkParser.parseUrl(url)?.let(pendingDeepLinks::offer)
        }
        launch {
            pushHandler.incomingNotifications().collect { push ->
                DeepLinkParser.parsePush(push.raw)?.let(pendingDeepLinks::offer)
            }
        }
        launch {
            deepLinkHandler.incomingUrls().collect { url ->
                DeepLinkParser.parseUrl(url)?.let(pendingDeepLinks::offer)
            }
        }
    }

    // Cold-start safe deep-link consumer: waits for status before routing recipient-scoped pushes.
    LaunchedEffect(pendingLink, status?.user?.id) {
        val link = pendingLink ?: return@LaunchedEffect
        when (val resolution = resolveDeepLink(link, status?.user?.id)) {
            DeepLinkResolution.Defer -> Unit
            DeepLinkResolution.Drop -> pendingDeepLinks.consume()
            is DeepLinkResolution.NavigateTab -> {
                pendingDeepLinks.consume()
                topLevel.replaceTabStack(resolution.tab, resolution.pushedRoutes)
            }
            is DeepLinkResolution.OpenStory -> {
                pendingDeepLinks.consume()
                pendingStoryId = resolution.storyId
            }
        }
    }

    val push: (OnvoRoute) -> Unit = { topLevel.add(it) }
    val pop: () -> Unit = { topLevel.removeLast() }
    val mentionNavigator: (String) -> Unit =
        remember(topLevel) { { username -> topLevel.add(Profile(username = username)) } }
    val currentUserHandle = status?.user?.username?.takeIf { it.isNotBlank() } ?: status?.user?.id ?: userId
    val showVerifyBanner = status?.user?.let { !it.emailVerified && !verifyDismissed } == true

    CompositionLocalProvider(
        LocalHomeTabReselect provides homeReselectTicks,
        LocalMentionNavigator provides mentionNavigator,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(OnvoColor.systemBackground),
        ) {
            if (showVerifyBanner) {
                VerifyEmailBanner(
                    onResend = { statusRepository.resendVerificationEmail() },
                    onDismiss = {
                        dismissStore.dismiss(userId)
                        verifyDismissed = true
                    },
                )
            }

            AdaptiveScaffold(
                modifier = Modifier.weight(1f),
                containerColor = OnvoColor.systemBackground,
                bottomBar = {
                    if (topLevel.activeStackDepth == 1) {
                        OnvoBottomTabBar(
                            activeTab = activeTab,
                            inboxBadge = status?.counts?.inboxBadge ?: 0,
                            notificationBadge = status?.counts?.notificationBadge ?: 0,
                            avatarUrl = status?.user?.avatarUrl,
                            onSelectTab = { tab ->
                                if (tab == OnvoTab.Notifications) {
                                    statusRepository.markNotificationsSeen()
                                }
                                if (tab == activeTab) {
                                    val popped = topLevel.popToTabRoot(tab.route)
                                    if (!popped && tab == OnvoTab.Timeline) {
                                        homeReselectTicks.tryEmit(Unit)
                                    }
                                } else {
                                    topLevel.switchTopLevel(tab.route)
                                }
                            },
                        )
                    }
                },
            ) { innerPadding ->
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                ) {
                    val render: @Composable (OnvoRoute) -> Unit = { route ->
                        RenderShellRoute(
                            route = route,
                            currentUserHandle = currentUserHandle,
                            plusActive = status?.user?.plusActive == true,
                            push = push,
                            pop = pop,
                            onOpenAppearance = { showAppearance = true },
                            onOpenCompose = { showCompose = true },
                            onOpenStory = { storyId -> pendingStoryId = storyId },
                            onOpenReport = { targetId, target -> reportTarget = targetId to target },
                            onShareProfile = { user -> shareProfileUser = user },
                            onShareStory = { story -> shareStory = story },
                            onOpenExternalUrl = { url -> inAppBrowser.open(url) },
                            onSignOut = { scope.launch { authRepository.logout() } },
                            onReplaceTab = { tab, routes -> topLevel.replaceTabStack(tab, routes) },
                        )
                    }

                    NavDisplay(
                        backStack = topLevel.backStack,
                        modifier =
                            Modifier.platformEdgeSwipeBack(
                                enabled = topLevel.activeStackDepth > 1 && !isModalRoute(currentRoute),
                                onSwipeBack = pop,
                            ),
                        onBack = pop,
                        entryDecorators =
                            listOf(
                                rememberSaveableStateHolderNavEntryDecorator(),
                                rememberViewModelStoreNavEntryDecorator(),
                            ),
                        transitionSpec = {
                            fadeIn(animationSpec = tween(durationMillis = 180)) togetherWith
                                fadeOut(animationSpec = tween(durationMillis = 180))
                        },
                        popTransitionSpec = {
                            fadeIn(animationSpec = tween(durationMillis = 180)) togetherWith
                                fadeOut(animationSpec = tween(durationMillis = 180))
                        },
                        entryProvider =
                            entryProvider {
                                entry<Timeline> { render(it) }
                                entry<Discover> { render(it) }
                                entry<Inbox> { render(it) }
                                entry<Notifications> { render(it) }
                                entry<ProfileTab> { render(it) }
                                entry<Thread> { render(it) }
                                entry<Profile> { render(it) }
                                entry<Category> { render(it) }
                                entry<Question> { render(it) }
                                entry<DirectMessages> { render(it) }
                                entry<DirectThread> { render(it) }
                                entry<Bookmarks> { render(it) }
                                entry<MyComments> { render(it) }
                                entry<Settings> { render(it) }
                                entry<SettingsEditProfile> { render(it) }
                                entry<SettingsAccount> { render(it) }
                                entry<SettingsAppearance> { render(it) }
                                entry<SettingsUsername> { render(it) }
                                entry<SettingsEmail> { render(it) }
                                entry<SettingsPhone> { render(it) }
                                entry<SettingsSafety> { render(it) }
                                entry<SettingsBlockedWords> { render(it) }
                                entry<SettingsBlockedAccounts> { render(it) }
                                entry<SettingsInbox> { render(it) }
                                entry<SettingsNotifications> { render(it) }
                                entry<SettingsQuietHours> { render(it) }
                                entry<SettingsAutoArchive> { render(it) }
                                entry<SettingsSessions> { render(it) }
                                entry<SettingsOgLinkCard> { render(it) }
                                entry<ProfileTheme> { render(it) }
                                entry<ProfileCharm> { render(it) }
                                entry<Subscription> { render(it) }
                                entry<SettingsChangePassword> { render(it) }
                                entry<SettingsDeleteAccount> { render(it) }
                                entry<OnvoLink> { render(it) }
                                entry<Followers> { render(it) }
                                entry<Premium>(metadata = modalEnterTransition) { render(it) }
                                entry<Compose>(metadata = modalEnterTransition) { render(it) }
                                entry<AnswerQuestion>(metadata = modalEnterTransition) { render(it) }
                                entry<QuotePost>(metadata = modalEnterTransition) { render(it) }
                                entry<AskQuestion>(metadata = modalEnterTransition) { render(it) }
                                entry<StoryViewer>(metadata = modalEnterTransition) { render(it) }
                                entry<StoryDeepLink>(metadata = modalEnterTransition) { render(it) }
                                entry<AddStory>(metadata = modalEnterTransition) { render(it) }
                                entry<Report>(metadata = modalEnterTransition) { render(it) }
                                entry<Browser>(metadata = modalEnterTransition) { render(it) }
                                entry<Auth> { }
                                entry<ForgotPassword> { }
                            },
                    )
                }
            }
        }

        if (!demoMode) {
            ServerPromptHost(status = status)
        }

        if (showAppearance) {
            AppearanceSheet(onDismiss = { showAppearance = false })
        }

        if (showCompose) {
            ComposeSheet(
                onDismiss = { showCompose = false },
                onPosted = {
                    showCompose = false
                    topLevel.returnToRoot(Timeline)
                },
            )
        }

        pendingStoryId?.let { storyId ->
            Dialog(
                onDismissRequest = { pendingStoryId = null },
                properties =
                    DialogProperties(
                        usePlatformDefaultWidth = false,
                        dismissOnClickOutside = false,
                    ),
            ) {
                StoryDeepLinkRoot(
                    storyId = storyId,
                    onDismiss = { pendingStoryId = null },
                    onOpenProfile = { handle ->
                        pendingStoryId = null
                        push(Profile(username = handle))
                    },
                    onReport = { id ->
                        pendingStoryId = null
                        reportTarget = id to ReportTarget.Story
                    },
                    onShareStory = { story -> shareStory = story },
                )
            }
        }

        reportTarget?.let { (targetId, target) ->
            ReportSheet(
                target = target,
                targetId = targetId,
                onDismiss = { reportTarget = null },
            )
        }

        shareProfileUser?.let { user ->
            val handle = user.username.ifBlank { user.id }
            ShareSheet(
                url = "$ONVO_WEB_BASE/$handle",
                onDismiss = { shareProfileUser = null },
                kind = ShareSheetKind.Profile,
                avatarUrl = user.avatarUrl,
                displayName = user.fullName.ifBlank { user.username },
                username = user.username,
                verified = user.isVerified,
                plusActive = status?.user?.plusActive == true,
                onOpenPremium = {
                    shareProfileUser = null
                    push(Premium)
                },
            )
        }

        shareStory?.let { story ->
            ShareSheet(
                url = "$ONVO_WEB_BASE/story/${story.id}",
                onDismiss = { shareStory = null },
                kind = ShareSheetKind.Post,
                text = story.caption.orEmpty(),
                avatarUrl = story.authorAvatarUrl,
                displayName = story.authorFullname.ifBlank { story.authorUsername },
                username = story.authorUsername,
                bodyText = story.caption,
                plusActive = status?.user?.plusActive == true,
                onOpenPremium = {
                    shareStory = null
                    push(Premium)
                },
            )
        }
    }
}

@Composable
private fun RenderShellRoute(
    route: OnvoRoute,
    currentUserHandle: String,
    plusActive: Boolean,
    push: (OnvoRoute) -> Unit,
    pop: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenCompose: () -> Unit,
    onOpenStory: (String) -> Unit,
    onOpenReport: (String, ReportTarget) -> Unit,
    onShareProfile: (User) -> Unit,
    onShareStory: (Story) -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    onSignOut: () -> Unit,
    onReplaceTab: (OnvoRoute, List<OnvoRoute>) -> Unit,
) {
    when (route) {
        Timeline ->
            TimelineRoot(
                onOpenThread = { postId, messageId -> push(Thread(postId = postId, messageId = messageId)) },
                onOpenProfile = { handle -> push(Profile(username = handle)) },
                onOpenBookmarks = { push(Bookmarks) },
                onOpenAppearance = onOpenAppearance,
                onOpenPremium = { push(Premium) },
                onOpenCompose = onOpenCompose,
            )
        Discover ->
            DiscoverRoot(
                onOpenCategory = { slug -> push(Category(slug = slug)) },
                onOpenProfile = { handle -> push(Profile(username = handle)) },
            )
        Inbox ->
            InboxRoot(
                onOpenDirectMessages = { push(DirectMessages) },
                onOpenInboxPrefs = { push(SettingsInbox) },
                onOpenProfile = { handle -> push(Profile(username = handle)) },
                onOpenThread = { postId -> push(Thread(postId = postId)) },
                onOpenPremium = { push(Premium) },
            )
        Notifications ->
            NotificationsRoot(
                onOpen = { destination ->
                    when (val destRoute = destination.toRoute()) {
                        is StoryDeepLink -> onOpenStory(destRoute.storyId)
                        is Question -> onReplaceTab(Inbox, listOf(destRoute))
                        else -> push(destRoute)
                    }
                },
                onOpenSettings = { push(SettingsNotifications) },
            )
        ProfileTab ->
            ProfileRoot(
                idOrUsername = currentUserHandle,
                isRoot = true,
                onBack = pop,
                onOpenThread = { postId, messageId -> push(Thread(postId = postId, messageId = messageId)) },
                onOpenProfile = { handle -> push(Profile(username = handle)) },
                onDirectMessage = { uid, username -> push(DirectThread(userId = uid, username = username)) },
                onOpenEditProfile = { push(SettingsEditProfile) },
                onOpenSettings = { push(Settings) },
                onOpenAppearance = onOpenAppearance,
                onOpenOnvoLink = { push(OnvoLink) },
                onShareProfile = onShareProfile,
                onReport = onOpenReport,
                onOpenExternalUrl = onOpenExternalUrl,
                onSignOut = onSignOut,
                onOpenFollowers = { uid, showFollowing -> push(Followers(userId = uid, showFollowing = showFollowing)) },
            )
        is Thread ->
            ThreadDetailRoot(
                postId = route.postId,
                messageId = route.messageId,
                onBack = pop,
                onOpenThread = { postId, messageId -> push(Thread(postId = postId, messageId = messageId)) },
                onOpenProfile = { handle -> push(Profile(username = handle)) },
            )
        is Profile ->
            ProfileRoot(
                idOrUsername = route.username ?: route.userId,
                isRoot = false,
                onBack = pop,
                onOpenThread = { postId, messageId -> push(Thread(postId = postId, messageId = messageId)) },
                onOpenProfile = { handle -> push(Profile(username = handle)) },
                onDirectMessage = { uid, username -> push(DirectThread(userId = uid, username = username)) },
                onOpenEditProfile = { push(SettingsEditProfile) },
                onOpenSettings = { push(Settings) },
                onOpenAppearance = onOpenAppearance,
                onOpenOnvoLink = { push(OnvoLink) },
                onShareProfile = onShareProfile,
                onReport = onOpenReport,
                onOpenExternalUrl = onOpenExternalUrl,
                onSignOut = onSignOut,
                onOpenFollowers = { uid, showFollowing -> push(Followers(userId = uid, showFollowing = showFollowing)) },
            )
        is Category ->
            CategoryFeedRoot(
                slug = route.slug,
                onBack = pop,
                onOpenThread = { postId, messageId -> push(Thread(postId = postId, messageId = messageId)) },
                onOpenProfile = { handle -> push(Profile(username = handle)) },
            )
        is Question ->
            InboxRoot(
                focusMessageId = route.messageId,
                onOpenDirectMessages = { push(DirectMessages) },
                onOpenInboxPrefs = { push(SettingsInbox) },
                onOpenProfile = { handle -> push(Profile(username = handle)) },
                onOpenThread = { postId -> push(Thread(postId = postId)) },
                onOpenPremium = { push(Premium) },
                onBack = pop,
            )
        DirectMessages ->
            DirectMessagesRoot(
                onBack = pop,
                onOpenThread = { uid, username -> push(DirectThread(userId = uid, username = username)) },
            )
        is DirectThread ->
            DirectThreadRoot(
                userId = route.userId,
                username = route.username,
                onBack = pop,
                onOpenProfile = { handle -> push(Profile(username = handle)) },
            )
        Bookmarks ->
            BookmarksRoot(
                onBack = pop,
                onOpenThread = { postId, messageId -> push(Thread(postId = postId, messageId = messageId)) },
                onOpenProfile = { handle -> push(Profile(username = handle)) },
            )
        MyComments ->
            MyCommentsRoot(
                onBack = pop,
                onConversation = { messageId, threadId ->
                    push(Thread(postId = threadId ?: messageId, messageId = messageId))
                },
            )
        Settings ->
            SettingsRoot(
                onNavigateProfile = { push(SettingsEditProfile) },
                onNavigateAccount = { push(SettingsAccount) },
                onNavigateSafety = { push(SettingsSafety) },
                onNavigateInbox = { push(SettingsInbox) },
                onNavigateNotifications = { push(SettingsNotifications) },
                onBack = pop,
                onNavigateAppearance = { push(SettingsAppearance) },
                onNavigateQuietHours = { push(SettingsQuietHours) },
                onNavigateAutoArchive = { push(SettingsAutoArchive) },
                onNavigateSessions = { push(SettingsSessions) },
                onNavigatePremium = { push(Premium) },
                onSignedOut = onSignOut,
            )
        SettingsEditProfile -> ProfileEditRoot(onBack = pop)
        SettingsAccount ->
            YourAccountRoot(
                onBack = pop,
                onNavigateUsername = { push(SettingsUsername()) },
                onNavigateEmail = { push(SettingsEmail()) },
                onNavigatePhone = { push(SettingsPhone()) },
                onNavigatePassword = { push(SettingsChangePassword) },
                onSignedOut = onSignOut,
            )
        SettingsAppearance -> AppearanceSettingsRoot(onBack = pop)
        is SettingsUsername -> UsernameEditRoot(onBack = pop, initial = route.initial)
        is SettingsEmail -> EmailEditRoot(onBack = pop, initial = route.initial)
        is SettingsPhone -> PhoneEditRoot(onBack = pop, initial = route.initial)
        SettingsSafety ->
            SafetyRoot(
                onBack = pop,
                onNavigateBlockedWords = { push(SettingsBlockedWords) },
                onNavigateBlockedAccounts = { push(SettingsBlockedAccounts) },
            )
        SettingsBlockedWords -> BlockedWordsRoot(onBack = pop)
        SettingsBlockedAccounts -> BlockedAccountsRoot(onBack = pop)
        SettingsInbox -> InboxRulesRoot(onBack = pop)
        SettingsNotifications -> NotificationPrefsRoot(onBack = pop)
        SettingsQuietHours -> ScheduleRoot(type = ScheduleType.Quiet, onBack = pop)
        SettingsAutoArchive -> ScheduleRoot(type = ScheduleType.Archive, onBack = pop)
        SettingsSessions -> SessionsRoot(onBack = pop, onSignedOut = onSignOut)
        SettingsOgLinkCard ->
            OgLinkCardRoot(
                plusActive = plusActive,
                onBack = pop,
                onOpenPremium = { push(Premium) },
            )
        ProfileTheme,
        ProfileCharm,
        -> ProfileEditRoot(onBack = pop)
        SettingsChangePassword -> PasswordEditRoot(onBack = pop)
        SettingsDeleteAccount -> YourAccountRoot(onBack = pop, onSignedOut = onSignOut)
        OnvoLink -> OnvoLinkRoot(onBack = pop)
        Premium,
        Subscription,
        ->
            PremiumRoot(
                onBack = pop,
                onOpenOgLinkCard = { push(SettingsOgLinkCard) },
            )
        is Followers ->
            FollowList(
                userId = route.userId,
                initialFollowing = route.showFollowing,
                onOpenProfile = { handle -> push(Profile(username = handle)) },
                onDismiss = pop,
            )
        Compose ->
            ComposeSheet(
                onDismiss = pop,
                onPosted = { pop() },
            )
        is AnswerQuestion ->
            InboxRoot(
                focusMessageId = route.messageId,
                onBack = pop,
            )
        is QuotePost ->
            ThreadDetailRoot(
                postId = route.postId,
                messageId = null,
                onBack = pop,
                onOpenThread = { postId, messageId -> push(Thread(postId = postId, messageId = messageId)) },
                onOpenProfile = { handle -> push(Profile(username = handle)) },
            )
        is AskQuestion ->
            AskComposer(
                recipientId = route.recipientId,
                recipientName = route.recipientName,
                onDismiss = pop,
            )
        is StoryViewer ->
            StoryDeepLinkRoot(
                storyId = route.authorId,
                onDismiss = pop,
                onOpenProfile = { handle -> push(Profile(username = handle)) },
                onReport = { id -> onOpenReport(id, ReportTarget.Story) },
                onShareStory = onShareStory,
            )
        is StoryDeepLink ->
            StoryDeepLinkRoot(
                storyId = route.storyId,
                onDismiss = pop,
                onOpenProfile = { handle -> push(Profile(username = handle)) },
                onReport = { id -> onOpenReport(id, ReportTarget.Story) },
                onShareStory = onShareStory,
            )
        AddStory -> AddStorySheet(onDismiss = pop, onCreated = { pop() })
        is Report ->
            ReportSheet(
                target = route.targetType,
                targetId = route.targetId,
                onDismiss = pop,
            )
        is Browser -> OnvoBrowserScreen(url = route.url, onClose = pop)
        Auth,
        ForgotPassword,
        -> Unit
    }
}

private fun isModalRoute(route: OnvoRoute): Boolean =
    when (route) {
        Compose,
        is AnswerQuestion,
        is QuotePost,
        is AskQuestion,
        is StoryViewer,
        is StoryDeepLink,
        AddStory,
        Premium,
        Subscription,
        is Browser,
        is Report,
        -> true
        else -> false
    }
