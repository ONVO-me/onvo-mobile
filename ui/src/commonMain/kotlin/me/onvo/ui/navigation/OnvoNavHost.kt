package me.onvo.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import me.onvo.ui.common.onvoText
import androidx.compose.ui.platform.LocalWindowInfo
import me.onvo.domain.feature.profile.CurrentUser
import me.onvo.domain.repository.AuthRepository
import me.onvo.domain.repository.UserRepository
import me.onvo.presentation.feature.generic.StoriesViewModel
import me.onvo.presentation.feature.misc.MusicPlayerViewModel
import me.onvo.ui.common.LocalMentionNavigator
import me.onvo.ui.feature.auth.LoginPasswordRoot
import me.onvo.ui.feature.auth.LoginRoot
import me.onvo.ui.feature.auth.ResetPasswordRoot
import me.onvo.ui.feature.auth.SignupRoot
import me.onvo.ui.feature.extras.BrowserRoot
import me.onvo.ui.feature.extras.CoderRoot
import me.onvo.ui.feature.extras.DrawingBoardRoot
import me.onvo.ui.feature.extras.MoviesRoot
import me.onvo.ui.feature.extras.MusicSearchRoot
import me.onvo.ui.feature.generic.DiscoveryRoot
import me.onvo.ui.feature.generic.MessagesRoot
import me.onvo.ui.feature.generic.PremiumRoot
import me.onvo.ui.feature.generic.ReportRoot
import me.onvo.ui.feature.home.HomeRoot
import me.onvo.ui.feature.misc.BookmarksRoot
import me.onvo.ui.feature.misc.FollowersRoot
import me.onvo.ui.feature.misc.MusicPlayerRoot
import me.onvo.ui.feature.misc.PostDetailsRoot
import me.onvo.ui.feature.misc.QrIdentityRoot
import me.onvo.ui.feature.misc.SendBoxRoot
import me.onvo.ui.feature.notifications.NotificationsRoot
import me.onvo.ui.feature.qr.QrCardRoot
import me.onvo.ui.feature.search.SearchRoot
import me.onvo.ui.feature.settings.EmailEditRoot
import me.onvo.ui.feature.settings.InboxRulesRoot
import me.onvo.ui.feature.settings.NotificationPrefsRoot
import me.onvo.ui.feature.settings.PasswordEditRoot
import me.onvo.ui.feature.settings.PhoneEditRoot
import me.onvo.ui.feature.settings.ProfileEditRoot
import me.onvo.ui.feature.settings.SafetyRoot
import me.onvo.ui.feature.settings.SettingsRoot
import me.onvo.ui.feature.settings.UsernameEditRoot
import me.onvo.ui.feature.settings.YourAccountRoot
import me.onvo.ui.feature.stories.AddStoryRoot
import me.onvo.ui.feature.stories.StoryViewerHost
import me.onvo.ui.theme.OnvoTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * Root nav host.
 *
 * [bottomTabIcons] is supplied by the caller (`:composeApp`) because Compose
 * Resources `Res` objects live in `:composeApp/commonResources` — `:ui` MUST
 * NOT reference them directly (that would invert the module dependency graph).
 * The map carries `active to inactive` `DrawableResource` per [BottomTab].
 */
@Composable
fun OnvoNavHost(
    bottomTabIcons: Map<BottomTab, Pair<DrawableResource, DrawableResource>>,
    authRepository: AuthRepository = koinInject(),
) {
    val scope = rememberCoroutineScope()
    SessionGate(
        state = authRepository.authState,
        signedOut = { SignedOutGraph() },
        restoring = { failed ->
            SessionRestoreScreen(failed, onRetry = { scope.launch { authRepository.restoreSession() } })
        },
        // Key the whole signed-in subtree on the user id: switching accounts (even Authenticated→
        // Authenticated without passing through Anonymous) rebuilds the NavDisplay, its per-entry
        // ViewModels, and the drawer's `fetchCurrentUser` effect — so the new account never inherits
        // the previous user's home feed/profile from a retained ViewModel.
        signedIn = { state -> key(state.userId) { SignedInShell(bottomTabIcons, state.userId) } },
    )
}

@Composable
private fun SignedOutGraph() {
    var screen by remember { mutableStateOf<OnvoRoute>(Login) }
    val current = screen
    when (current) {
        Login ->
            LoginRoot(
                onNavigateHome = { },
                onNavigateSignup = { screen = Signup },
                onNavigateForgotPassword = { screen = ForgotPassword },
                onNavigateToPassword = { candidate ->
                    screen =
                        LoginPassword(
                            candidateId = candidate.id,
                            username = candidate.username,
                            fullname = candidate.fullname,
                            avatarUrl = candidate.avatarUrl,
                            emailOrPhone = candidate.email ?: candidate.phone,
                        )
                },
                // RN `openTerms` → in-app WebView. Signed-out Browser destination below.
                onOpenTerms = { screen = Browser(url = "https://onvo.me/terms?theme=dark") },
            )
        is Browser -> BrowserRoot(url = current.url, onClose = { screen = Login })
        is LoginPassword ->
            LoginPasswordRoot(
                candidateId = current.candidateId,
                username = current.username,
                fullname = current.fullname,
                avatarUrl = current.avatarUrl,
                emailOrPhone = current.emailOrPhone,
                onBack = { screen = Login },
                onNavigateHome = { },
                onNavigateForgotPassword = { screen = ForgotPassword },
            )
        Signup ->
            SignupRoot(
                onNavigateHome = { },
                onNavigateLogin = { screen = Login },
            )
        ForgotPassword -> ResetPasswordRoot(onNavigateLogin = { screen = Login })
        else ->
            LoginRoot(
                onNavigateHome = { },
                onNavigateSignup = { screen = Signup },
                onNavigateForgotPassword = { screen = ForgotPassword },
                onNavigateToPassword = { },
            )
    }
}

enum class BottomTab(
    val route: OnvoRoute,
) {
    HomeTab(Home),
    DiscoveryTab(Discovery),
    MessagesTab(Messages),
    NotificationsTab(Notifications),
    SearchTab(Search),
}

/**
 * Per-entry [NavDisplay] metadata that reproduces RN's `slide_from_bottom` modal presentation
 * (`navigations/modalsConfig.js:42-78`): the modal slides up from the bottom edge while the route
 * beneath fades out. Attached only to the modal routes in [isModalRoute] via `entry(metadata = …)`;
 * every other route uses NavDisplay's global fade `transitionSpec`. The matching dismissal is the
 * global `popTransitionSpec` (a fade), exactly as the previous [androidx.compose.animation.AnimatedContent]
 * faded a modal out on pop. Durations (280ms in / 200ms fade) are carried over unchanged.
 */
private val modalEnterTransition: Map<String, Any> =
    NavDisplay.transitionSpec {
        slideInVertically(animationSpec = tween(durationMillis = 280)) { fullHeight -> fullHeight } togetherWith
            fadeOut(animationSpec = tween(durationMillis = 200))
    }

@Composable
private fun SignedInShell(bottomTabIcons: Map<BottomTab, Pair<DrawableResource, DrawableResource>>, userId: String) {
    // Nav3-native multi-tab back stack (official `nav3-recipes` TopLevelBackStack model): one flattened
    // back stack across all visited tabs, so a single NavDisplay renders everything, per-tab history is
    // independent, and per-entry ViewModelStores survive tab switches (only cleared on a real pop).
    val topLevel = rememberSavedTopLevelBackStack(Home)
    // The BottomTab the user is on, derived from the active top-level key so the header/badge/bottom-bar
    // `when (activeTab)` logic below stays unchanged.
    val pushHandler = koinInject<me.onvo.platform.push.PushHandler>()
    LaunchedEffect(pushHandler, userId) {
        pushHandler.incomingNotifications().collect { push ->
            val route = pushRoute(push.raw, userId) ?: return@collect
            val tab = if (route is DirectThread || route is NotificationInboxMessage) Messages else Notifications
            topLevel.switchTopLevel(tab)
            while (topLevel.activeStackDepth > 1) topLevel.removeLast()
            if (route is DirectThread) topLevel.add(DirectMessages)
            topLevel.add(route)
        }
    }
    val activeTab = BottomTab.entries.firstOrNull { it.route == topLevel.topLevelKey } ?: BottomTab.HomeTab
    // One MusicPlayerViewModel shared by the persistent MiniPlayerBar (composed OUTSIDE NavDisplay)
    // and the full-screen MusicPlayerRoot entry. Obtained at the shell level (app-global owner, above
    // the per-entry ViewModelStore decorator) so both surfaces resolve the SAME instance — after the
    // Nav3 migration they were getting different VMs, so non-repository state (isSaved, queue tab) diverged.
    val musicPlayerViewModel: MusicPlayerViewModel = koinViewModel()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    // Lives above the composer entry so delivery confirmation survives returning Home.
    val snackbar = remember { SnackbarHostState() }
    val messageSentText = onvoText("Message sent", "تم إرسال الرسالة")
    val windowSize = LocalWindowInfo.current.containerSize
    val currentRoute = topLevel.backStack.lastOrNull()
    // A resized drawer must not reveal its old drag offset behind a modal composer.
    // Navigation also dismisses the menu; drawing gestures belong to the canvas.
    LaunchedEffect(windowSize, currentRoute) { drawerState.snapTo(DrawerValue.Closed) }

    // System / gesture back. [NavDisplay] (below) installs its own back handler over the flattened
    // back stack and owns ALL in-app back: pop within the active tab, then fall back through
    // previously-visited tabs, exiting only when a single tab root remains. NavDisplay's handler is
    // disabled at back-stack size 1, and drawer-close at deeper levels is handled inside its `onBack`.
    // This shell handler therefore fills only the one gap NavDisplay can't reach: closing an open
    // drawer while at the root (size 1), where NavDisplay's handler is off.
    PlatformBackHandler(enabled = drawerState.isOpen && topLevel.backStack.size <= 1) {
        scope.launch { drawerState.close() }
    }

    val authRepo = koinInject<AuthRepository>()
    val userRepo = koinInject<UserRepository>()
    val currentUser by userRepo.currentUser.collectAsStateWithLifecycle(initialValue = null)
    // Trigger a fetch when the drawer first composes (and after sign-in).
    LaunchedEffect(Unit) { userRepo.fetchCurrentUser() }
    val drawerIcons = LocalDrawerIcons.current

    // RN parity (`components/global/menuBar.jsx:85-93`): re-tapping the
    // already-selected Home tab scrolls its FlatList to the top via
    // `sharedRefs.homeFlatListRef`. In KMP we publish a re-tap EVENT through
    // [LocalHomeTabReselect]; [HomeRoot] collects it and calls
    // `lazyListState.animateScrollToItem(0)` for each event. A replay-0
    // SharedFlow (not a StateFlow) so a re-composed HomeRoot — e.g. on returning
    // from a pushed screen — is NOT replayed an old tick (which would scroll the
    // feed to the top and discard the saved scroll position).
    val homeReselectTicks = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }

    // RN parity (`menuBar.jsx:78-83`): tapping Messages or Notifications
    // hides their count badge immediately (`setIsMsgsCount(false)` /
    // `setIsNotisCount(false)`) and the badge stays hidden until the next
    // count refresh from the backend. KMP equivalent: a per-tab boolean
    // flipped off on tap, reset to true whenever the underlying count value
    // changes (see the two `LaunchedEffect`s below).
    val showBadge = remember { mutableStateMapOf(BottomTab.MessagesTab to true, BottomTab.NotificationsTab to true) }
    LaunchedEffect(currentUser?.counts?.messages) { showBadge[BottomTab.MessagesTab] = true }
    LaunchedEffect(currentUser?.counts?.notifications) { showBadge[BottomTab.NotificationsTab] = true }

    // RN parity (`leftMenu.jsx:40-64`): logout fires a confirm Alert before
    // calling the backend logout. KMP mirrors with an AlertDialog whose
    // visibility is gated on this state flag.
    var showLogoutConfirm by remember { mutableStateOf(false) }
    // RN parity (`leftMenu.jsx:96-98`): Airwave footer shows an Alert
    // "Coming soon". KMP surfaces the same copy through a snackbar host
    // hosted at the SignedInShell level — driven by this flag set when the
    // drawer entry is tapped.
    var showAirwaveSoon by remember { mutableStateOf(false) }

    CompositionLocalProvider(LocalHomeTabReselect provides homeReselectTicks) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = drawerState.isOpen || BottomTab.entries.any { it.route == currentRoute },
            // RN parity (`navigations/TabsNavigator.jsx:66`): drawer overlay is
            // rgba(25,25,25,0.75). Material3's default scrim (black @ 32%) is too
            // light and the wrong hue.
            scrimColor = Color(0xBF191919),
            drawerContent = {
                // RN parity (`TabsNavigator.jsx:14-15,64`): drawer width is 80%
                // of screen. Material3 ModalDrawerSheet defaults to ~360dp; KMP
                // overrides via `fillMaxWidth(0.8f)`. (Compose Desktop has no
                // `LocalConfiguration` and computing exact pixels would require
                // platform-specific code — the proportional override works the
                // same on Android, iOS, and Desktop.)
                ModalDrawerSheet(
                    modifier = Modifier.fillMaxWidth(0.8f),
                    // RN parity (`navigations/TabsNavigator.jsx:63`): drawer background is
                    // pure black (#000). Material3's default drawer container is `surface`
                    // (#151517), which reads as dark grey rather than RN's black.
                    drawerContainerColor = OnvoTheme.colors.background,
                ) {
                    LeftMenu(
                        drawerIcons = drawerIcons,
                        currentUser = currentUser,
                        onProfileClicked = {
                            scope.launch { drawerState.close() }
                            topLevel.add(Profile())
                        },
                        onPremiumClicked = {
                            scope.launch { drawerState.close() }
                            topLevel.add(Premium)
                        },
                        onBookmarksClicked = {
                            scope.launch { drawerState.close() }
                            topLevel.add(Bookmarks)
                        },
                        onSettingsClicked = {
                            scope.launch { drawerState.close() }
                            topLevel.add(Settings)
                        },
                        // RN parity (`leftMenu.jsx:91-93`): Privacy Policy opens the in-app
                        // browser at onvo.me/privacy; Support opens the @onvo_me X page
                        // (RN `Linking.openURL` → KMP routes through the in-app browser).
                        onPolicyClicked = {
                            scope.launch { drawerState.close() }
                            topLevel.add(Browser(url = "https://onvo.me/privacy?theme=dark"))
                        },
                        onSupportClicked = {
                            scope.launch { drawerState.close() }
                            topLevel.add(Browser(url = "https://x.com/onvo_me"))
                        },
                        onAirwaveClicked = {
                            scope.launch { drawerState.close() }
                            showAirwaveSoon = true
                        },
                        onLogoutClicked = { showLogoutConfirm = true },
                    )
                }
            },
        ) {
            Column(Modifier.fillMaxSize().background(OnvoTheme.colors.background)) {
                val currentRoute = topLevel.backStack.lastOrNull() ?: Home
                // RN parity: the bottom tab bar belongs to the tab navigator, so it shows ONLY on a
                // tab ROOT (Home/Discovery/Messages/Notifications/Search with nothing pushed on top).
                // Pushing any detail screen (PostDetails, Profile, Followers, Settings + sub-screens…)
                // or modal (SendBox, Reply, Premium, StoryViewer, full-screen player…) deepens the
                // active tab's sub-stack past 1 and hides the tab bar; popping back to the tab root
                // restores it automatically via recomposition (the read of
                // [TopLevelBackStack.activeStackDepth] is snapshot-observable). This subsumes the
                // former immersive-route special-case (story viewer / player are pushed → depth > 1).
                // See NAV3_MIGRATION.md §2.8.
                val showBottomBar = topLevel.activeStackDepth == 1
                // The now-playing mini-player is a SEPARATE, persistent control (RN keeps
                // `PlayerBottom` mounted across pushed tab screens — it is NOT scoped to tab roots).
                // It therefore stays on tab roots AND on pushed non-modal detail screens, and hides
                // only under a modal/immersive presentation ([isModalRoute] — SendBox/Reply/Premium/
                // StoryViewer/AddStory/full-screen player/…). It self-hides when nothing is playing.
                val showMiniPlayer = !isModalRoute(currentRoute)
                Box(Modifier.weight(1f)) {
                    // RN parity (`PagesHeader.jsx`): every non-Home tab renders a
                    // 90dp header with a drawer-toggle avatar (so the drawer is
                    // reachable from Discovery/Messages/Notifications/Search,
                    // matching RN's `isMainStack` branch). Home owns its own
                    // 200dp [HomeHeader] inside [HomeRoot] and skips this band.
                    val showPagesHeader =
                        currentRoute === activeTab.route &&
                            activeTab != BottomTab.HomeTab
                    Column(Modifier.fillMaxSize()) {
                        if (showPagesHeader) {
                            me.onvo.ui.common.PagesHeader(
                                title =
                                    when (activeTab) {
                                        BottomTab.DiscoveryTab -> "Discovery"
                                        BottomTab.MessagesTab -> onvoText("Inbox", "الرسائل")
                                        BottomTab.NotificationsTab -> "Notifications"
                                        BottomTab.SearchTab -> "Search"
                                        BottomTab.HomeTab -> ""
                                    },
                                avatarUrl = currentUser?.user?.avatarUrl,
                                onMenuClick = { scope.launch { drawerState.open() } },
                                // RN parity (`MessagesScreen.jsx:29`): the Messages header
                                // title is prefixed with the live message count → "N Messages".
                                count =
                                    if (activeTab == BottomTab.MessagesTab) {
                                        "${currentUser?.counts?.messages ?: 0}"
                                    } else {
                                        null
                                    },
                                actions = {
                                    // RN parity (`SearchScreen.jsx:94`, `NotificationsScreen.jsx:28`):
                                    // a settings gear in the header right slot opens Settings.
                                    if (activeTab == BottomTab.MessagesTab) {
                                        IconButton(onClick = { topLevel.add(DirectMessages) }) {
                                            Icon(Icons.AutoMirrored.Filled.Send, onvoText("Direct messages", "الرسائل الخاصة"),
                                                tint = OnvoTheme.colors.accent)
                                        }
                                    }
                                    if (activeTab == BottomTab.SearchTab || activeTab == BottomTab.NotificationsTab) {
                                        IconButton(onClick = { topLevel.add(Settings) }) {
                                            Icon(
                                                Icons.Filled.Settings,
                                                contentDescription = "Settings",
                                                tint = OnvoTheme.colors.onSurface,
                                            )
                                        }
                                    }
                                },
                            )
                        }
                        Box(Modifier.weight(1f)) {
                            // RN parity (`navigations/modalsConfig.js:42-78` + `RootNavigator.jsx:23,33`):
                            // modal-presented routes (Reply / Stories / SendBox / Premium / …) slide up from
                            // the bottom; non-modal pushes use a fade. [NavDisplay] renders [topLevel]'s single
                            // flattened back stack (NavKey is not required): its global transitionSpec /
                            // popTransitionSpec fade, and each modal route attaches a per-entry slide-up via
                            // [modalEnterTransition] metadata.
                            //
                            // Swipe-back: [rememberSwipeBackModifier] stays on the NavDisplay container for
                            // modal routes (a >100dp rightward drag pops the stack). RN's
                            // `fullScreenGestureEnabled` is iOS-only; Desktop has no touch swipe so the same
                            // code is a no-op there, and Android additionally gets predictive-back from
                            // NavDisplay itself. Tabs are excluded so a misfired swipe never jumps the stack.
                            //
                            // Each entry delegates to [RenderRoute] (the exhaustive route→Root `when`, kept
                            // intact), so the destination wiring is unchanged; the ViewModelStore decorator
                            // (below) changes ViewModel SCOPING from process-global to per-entry. See
                            // NAV3_MIGRATION.md for the full list of intentional behaviour changes.
                            val push: (OnvoRoute) -> Unit = { topLevel.add(it) }
                            // On-screen back buttons + swipe-back: a plain pop (TopLevelBackStack.removeLast
                            // is internally guarded against emptying the start root).
                            val pop: () -> Unit = { topLevel.removeLast() }
                            // System/predictive back: close an open drawer first, otherwise pop. NavDisplay
                            // only fires this while the back stack can pop (size > 1); the size-1 drawer case
                            // is handled by the shell PlatformBackHandler above.
                            val onSystemBack: () -> Unit = {
                                if (drawerState.isOpen) scope.launch { drawerState.close() } else topLevel.removeLast()
                            }
                            val onOpenDrawer: () -> Unit = { scope.launch { drawerState.open() } }
                            val currentUserAvatar = currentUser?.user?.avatarUrl
                            // Shell-scoped StoriesViewModel shared by the Home strip AND the StoryViewer.
                            // Obtained here (above the per-entry ViewModelStore decorator) so both use the
                            // SAME loaded feed: tapping a ring opens THAT author (the viewer no longer
                            // re-fetches a different, viewed-excluded/reordered feed and falls back to the
                            // first unviewed story), and viewing dims the home ring. See StoriesViewModel doc.
                            val storiesViewModel: StoriesViewModel = koinViewModel()
                            // Ambient @mention → profile navigator (parallels LocalUriHandler for URLs):
                            // provided to EVERY route so body text everywhere (feed, detail, discovery,
                            // profile, inbox) gets clickable mentions with a single wiring point. RN sends
                            // the username with the `@` stripped → ProfilePage; Profile(username=…) resolves
                            // the same way. Remembered on the stable [topLevel] so the value identity is
                            // constant across recompositions (a fresh lambda would invalidate the subtree).
                            val mentionNavigator: (String) -> Unit =
                                remember(topLevel) { { username -> topLevel.add(Profile(username = username)) } }
                            val render: @Composable (OnvoRoute) -> Unit = { route ->
                                CompositionLocalProvider(LocalMentionNavigator provides mentionNavigator) {
                                    RenderRoute(
                                        route, push, pop, onOpenDrawer, currentUserAvatar, storiesViewModel, musicPlayerViewModel,
                                        onPublishedHome = { topLevel.returnToRoot(Home) },
                                        onMessageSentHome = {
                                            topLevel.returnToRoot(Home)
                                            scope.launch { snackbar.showSnackbar(messageSentText) }
                                        },
                                    )
                                }
                            }
                            NavDisplay(
                                backStack = topLevel.backStack,
                                modifier =
                                    Modifier
                                        .platformEdgeSwipeBack(
                                            enabled = topLevel.activeStackDepth > 1,
                                            onSwipeBack = pop,
                                        )
                                        .then(
                                            if (isModalRoute(currentRoute)) {
                                                rememberSwipeBackModifier(enabled = topLevel.backStack.size > 1, onSwipeBack = pop)
                                            } else {
                                                Modifier
                                            },
                                        ),
                                onBack = onSystemBack,
                                // Per-entry decorators (order matters: saveable-state outer, ViewModelStore
                                // inner). The ViewModelStore decorator scopes each screen's ViewModel to its
                                // back-stack entry and clears it on a real pop — replacing the former
                                // process-global ViewModelStore. Entries stay in the flattened back stack
                                // across tab switches, so a tab's ViewModels survive switching away and back.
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
                                        // ── Canonical iOS 5 tabs + 7 core routes + settings/modals ──
                                        entry<Timeline> { render(it) }
                                        entry<Discover> { render(it) }
                                        entry<Inbox> { render(it) }
                                        entry<ProfileTab> { render(it) }
                                        entry<Thread> { render(it) }
                                        entry<Category> { render(it) }
                                        entry<Question> { render(it) }
                                        entry<SettingsEditProfile> { render(it) }
                                        entry<SettingsAccount> { render(it) }
                                        entry<SettingsBlockedWords> { render(it) }
                                        entry<SettingsBlockedAccounts> { render(it) }
                                        entry<SettingsQuietHours> { render(it) }
                                        entry<SettingsAutoArchive> { render(it) }
                                        entry<SettingsSessions> { render(it) }
                                        entry<SettingsOgLinkCard> { render(it) }
                                        entry<ProfileTheme> { render(it) }
                                        entry<ProfileCharm> { render(it) }
                                        entry<Subscription> { render(it) }
                                        entry<TrendingDrawings> { render(it) }
                                        entry<SettingsChangePassword> { render(it) }
                                        entry<SettingsDeleteAccount> { render(it) }
                                        entry<OnvoLink> { render(it) }
                                        entry<Compose>(metadata = modalEnterTransition) { render(it) }
                                        entry<AnswerQuestion>(metadata = modalEnterTransition) { render(it) }
                                        entry<QuotePost>(metadata = modalEnterTransition) { render(it) }
                                        entry<AskQuestion>(metadata = modalEnterTransition) { render(it) }
                                        entry<StoryDeepLink>(metadata = modalEnterTransition) { render(it) }
                                        entry<Auth> { }
                                        // ── Tab roots + non-modal pushes (fade) ──
                                        entry<Home> { render(it) }
                                        entry<Discovery> { render(it) }
                                        entry<Messages> { render(it) }
                                        entry<DirectMessages> { render(it) }
                                        entry<DirectThread> { render(it) }
                                        entry<Notifications> { render(it) }
                                        entry<Search> { render(it) }
                                        entry<Profile> { render(it) }
                                        entry<PostDetails> { render(it) }
                                        entry<Followers> { render(it) }
                                        entry<Bookmarks> { render(it) }
                                        entry<MyComments> { render(it) }
                                        entry<Settings> { render(it) }
                                        entry<SettingsYourAccount> { render(it) }
                                        entry<SettingsSafety> { render(it) }
                                        entry<SettingsInbox> { render(it) }
                                        entry<SettingsNotifications> { render(it) }
                                        entry<ProfileEdit> { render(it) }
                                        entry<UsernameEdit> { render(it) }
                                        entry<PasswordEdit> { render(it) }
                                        entry<EmailEdit> { render(it) }
                                        entry<PhoneEdit> { render(it) }
                                        entry<IdQr> { render(it) }
                                        entry<QrCard> { render(it) }
                                        // ── Modal routes (slide up from bottom) ──
                                        entry<SendBox>(metadata = modalEnterTransition) { render(it) }
                                        entry<Conversation>(metadata = modalEnterTransition) { render(it) }
                                        entry<Reply>(metadata = modalEnterTransition) { render(it) }
                                        entry<StoryViewer>(metadata = modalEnterTransition) { render(it) }
                                        entry<AddStory>(metadata = modalEnterTransition) { render(it) }
                                        entry<PlayerFullScreen>(metadata = modalEnterTransition) { render(it) }
                                        entry<Premium>(metadata = modalEnterTransition) { render(it) }
                                        entry<Coder>(metadata = modalEnterTransition) { render(it) }
                                        entry<Browser>(metadata = modalEnterTransition) { render(it) }
                                        entry<BoardDrawing>(metadata = modalEnterTransition) { render(it) }
                                        entry<Music>(metadata = modalEnterTransition) { render(it) }
                                        entry<Movies>(metadata = modalEnterTransition) { render(it) }
                                        entry<Report>(metadata = modalEnterTransition) { render(it) }
                                        // ── Signed-out routes never enter this stack; render nothing if seen. ──
                                        entry<Onboarding> { }
                                        entry<Login> { }
                                        entry<LoginPassword> { }
                                        entry<Signup> { }
                                        entry<ForgotPassword> { }
                                    },
                            )
                        }
                    }
                    SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
                }
                // Persistent now-playing mini-player (RN `PlayerBottom`, `menuBar.jsx:106`). Mounts
                // above the tab bar on tab roots and stays on pushed non-modal detail screens; it is
                // auto-hiding (returns null when `state.nowPlaying == null`), so the slot has no
                // layout cost when nothing is playing. Tap-to-expand pushes the [PlayerFullScreen]
                // route (a modal route → slides up via its per-entry transition).
                if (showMiniPlayer) {
                    me.onvo.ui.feature.music.MiniPlayerBar(
                        onExpand = { topLevel.add(PlayerFullScreen) },
                        viewModel = musicPlayerViewModel,
                    )
                }
                if (showBottomBar) {
                    // RN parity (`menuBar.jsx`): the tab bar's top hairline is the lighter
                    // translucent border (rgba(255,255,255,0.2)), not the opaque #222 border.
                    HorizontalDivider(color = OnvoTheme.colors.mediumBorder)
                    // RN parity (`components/menus/BottomMenu.jsx`): iOS uses
                    // `BlurView intensity={35}` + alpha overlay on the tab bar
                    // background. Compose 1.5+ supports `Modifier.blur()`; we apply a
                    // 25dp blur to a backdrop Box layered behind the NavigationBar so
                    // the bar itself stays sharp while the surface reads as frosted.
                    // The NavigationBar's containerColor is the translucent tint that
                    // sits on top of the blurred backdrop.
                    //
                    // RN tab bar height (`menuBar.jsx:174-184`):
                    //   • iOS  — minHeight 60dp + paddingTop 10dp + paddingBottom 40dp ≈ 110dp
                    //     (the 40dp bottom pad sits inside the iOS home-indicator safe-area)
                    //   • Android — minHeight 40dp + paddingTop 15dp + paddingBottom 15dp ≈ 70dp
                    // KMP runs Desktop primarily and has no notion of an iOS home-indicator
                    // safe area, so the Desktop target matches the Android sizing (~70dp).
                    // Mobile KMP targets follow Material3 NavigationBar defaults which handle
                    // platform safe-areas automatically.
                    Box {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(70.dp)
                                .blur(25.dp)
                                .background(OnvoTheme.colors.background.copy(alpha = 0.5f)),
                        )
                        NavigationBar(
                            containerColor = OnvoTheme.colors.background.copy(alpha = 0.6f),
                        ) {
                            BottomTab.entries.forEach { tab ->
                                val selected = tab == activeTab
                                val icons = bottomTabIcons[tab]
                                // RN parity (`menuBar.jsx:114-128`): red count pill on
                                // Messages + Notifications tabs when count > 0. The badge
                                // is also suppressed locally via `isMsgsCount`/`isNotisCount`
                                // after the tab is tapped (see `showBadge` above) — RN
                                // re-enables it on the next backend count refresh; KMP
                                // re-enables via a `LaunchedEffect` keyed to the count.
                                //
                                // RN badge text size is 11sp (`menuBar.jsx:159-164` —
                                // `fontSize: 11`). Material3's `Badge` defaults to the
                                // `LabelSmall` token which is 11sp / FontWeight.Medium —
                                // so the Compose default already matches RN; no explicit
                                // `textStyle` override needed.
                                val rawCount =
                                    when (tab) {
                                        BottomTab.MessagesTab -> currentUser?.counts?.messages ?: 0
                                        BottomTab.NotificationsTab -> currentUser?.counts?.notifications ?: 0
                                        else -> 0
                                    }
                                val badgeVisible = rawCount > 0 && (showBadge[tab] != false)
                                NavigationBarItem(
                                    selected = selected,
                                    // RN parity (`components/global/menuBar.jsx`): the custom tab bar
                                    // tints icons only — it draws no selection pill. Material3's default
                                    // mauve `secondaryContainer` indicator is not in the RN design.
                                    colors =
                                        androidx.compose.material3.NavigationBarItemDefaults.colors(
                                            indicatorColor = Color.Transparent,
                                        ),
                                    onClick = {
                                        if (selected) {
                                            // Re-tap on the already-selected tab. RN parity
                                            // (`menuBar.jsx:85-93`): emit a scroll-to-top
                                            // tick for Home; other tabs no-op for now.
                                            if (tab == BottomTab.HomeTab) {
                                                homeReselectTicks.tryEmit(Unit)
                                            }
                                            // RN parity (`menuBar.jsx:78-83`): tap on
                                            // Messages/Notifications clears the local badge
                                            // flag until the next count refresh.
                                            if (tab == BottomTab.MessagesTab || tab == BottomTab.NotificationsTab) {
                                                showBadge[tab] = false
                                            }
                                        } else {
                                            // Select this tab. TopLevelBackStack seeds its stack on
                                            // first visit and moves it to the end (most-recent order) on
                                            // re-visit; the tab's prior history + state are retained.
                                            topLevel.switchTopLevel(tab.route)
                                            // Tap on a non-selected Messages/Notifications
                                            // tab also dismisses the badge — RN's
                                            // `handlePress` runs the `setIs…Count(false)`
                                            // branch even when navigating to it for the
                                            // first time (`menuBar.jsx:78-83` runs after
                                            // the navigation guard).
                                            if (tab == BottomTab.MessagesTab || tab == BottomTab.NotificationsTab) {
                                                showBadge[tab] = false
                                            }
                                        }
                                    },
                                    icon = {
                                        // RN parity (`menuBar.jsx:202` tintColor = colors.mainColor = #fff in
                                        // dark): the tab PNGs are monochrome black masks, so they must be
                                        // tinted to be visible on the dark bar. `Icon` tints the mask (active vs
                                        // inactive differ by the filled/outline PNG shape, both white).
                                        val tabIcon: @Composable () -> Unit = {
                                            if (icons != null) {
                                                val (active, inactive) = icons
                                                androidx.compose.material3.Icon(
                                                    painter = painterResource(if (selected) active else inactive),
                                                    contentDescription = when (tab) {
                                                        BottomTab.HomeTab -> onvoText("Timeline", "التايم لاين")
                                                        BottomTab.DiscoveryTab -> onvoText("Discover", "اكتشف")
                                                        BottomTab.MessagesTab -> onvoText("Inbox", "الرسائل")
                                                        BottomTab.NotificationsTab -> onvoText("Notifications", "الإشعارات")
                                                        BottomTab.SearchTab -> onvoText("Search", "بحث")
                                                    },
                                                    tint = OnvoTheme.colors.onSurface,
                                                    modifier = Modifier.size(26.dp),
                                                )
                                            }
                                        }
                                        if (badgeVisible) {
                                            androidx.compose.material3.BadgedBox(
                                                badge = {
                                                    androidx.compose.material3.Badge(
                                                        containerColor = OnvoTheme.colors.accent,
                                                        // RN badge text is white (`menuBar.jsx:159`); onPrimary
                                                        // is black, which is unreadable on the purple pill.
                                                        contentColor = OnvoTheme.colors.onSurface,
                                                    ) {
                                                        Text(if (rawCount > 99) "99+" else "$rawCount")
                                                    }
                                                },
                                            ) { tabIcon() }
                                        } else {
                                            tabIcon()
                                        }
                                    },
                                )
                            }
                        } // close inner NavigationBar
                    } // close outer Box (frosted backdrop + bar)
                } // close if (showBottomBar)
            }
        }

        // RN parity (`leftMenu.jsx:40-64`): logout fires a confirm Alert with
        // Cancel + Log out buttons. Only the affirmative button calls logout.
        if (showLogoutConfirm) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showLogoutConfirm = false },
                title = { Text("Log out") },
                text = { Text("Are you sure you want to log out?") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showLogoutConfirm = false
                            scope.launch {
                                drawerState.close()
                                authRepo.logout()
                            }
                        },
                    ) {
                        Text("Log out")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showLogoutConfirm = false }) {
                        Text("Cancel")
                    }
                },
            )
        }

        // RN parity (`leftMenu.jsx:96-98`): Airwave footer shows a "Coming soon"
        // Alert. KMP surfaces it as a small AlertDialog for the same affordance —
        // a snackbar host doesn't exist at this scope, so a dialog is the
        // minimal-friction equivalent. Closes on either button or backdrop tap.
        if (showAirwaveSoon) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showAirwaveSoon = false },
                title = { Text("Coming Soon") },
                text = { Text("Airwave will be available in next update") },
                confirmButton = {
                    TextButton(onClick = { showAirwaveSoon = false }) { Text("OK") }
                },
            )
        }
    } // close CompositionLocalProvider(LocalHomeTabReselect …)
}

@Composable
private fun LeftMenu(
    drawerIcons: DrawerIcons?,
    currentUser: CurrentUser?,
    onProfileClicked: () -> Unit,
    onPremiumClicked: () -> Unit,
    onBookmarksClicked: () -> Unit,
    onSettingsClicked: () -> Unit,
    onPolicyClicked: () -> Unit,
    onSupportClicked: () -> Unit,
    onAirwaveClicked: () -> Unit,
    onLogoutClicked: () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 25.dp)) {
        // ─── Header: Logo + LogoWord pair (RN parity). ───────────────────
        // RN parity (`leftMenu.jsx:151-154, 186-191`): a 70×100 Logo PNG plus
        // an 80×100 LogoWord PNG side-by-side at `marginTop:50, marginLeft:5`.
        // KMP uses the migrated `logo` (mark) + `logo_word` (wordmark) handles
        // shipped via the [DrawerIcons] bundle so previews without the
        // CompositionLocal still compose (text fallback).
        Spacer(Modifier.height(50.dp))
        Row(
            modifier = Modifier.padding(start = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (drawerIcons != null) {
                // Mark (icon glyph, `logo_small`) + wordmark, mirroring RN's `<Logo/> + <LogoWord/>`.
                // The mark is a 1:1 glyph so it's sized square (the old 70×100 box stretched it, and
                // before issue #7 the bound asset was a SECOND wordmark → "ONVO" rendered twice).
                Image(
                    painter = painterResource(drawerIcons.logo),
                    contentDescription = null,
                    // RN tints the logo mark with `mainColor` (white). The migrated `logo_small` is a
                    // black glyph, so it's invisible on the black drawer until tinted.
                    colorFilter = ColorFilter.tint(OnvoTheme.colors.onSurface),
                    modifier = Modifier.size(40.dp),
                )
                Spacer(Modifier.width(OnvoTheme.spacing.xs))
                Image(
                    painter = painterResource(drawerIcons.logoWord),
                    contentDescription = "ONVO",
                    // RN tints the wordmark with `mainColor` (white); keep parity (asset is already white).
                    colorFilter = ColorFilter.tint(OnvoTheme.colors.onSurface),
                    modifier = Modifier.size(width = 80.dp, height = 100.dp),
                )
            } else {
                Text(
                    "ONVO",
                    style = OnvoTheme.typography.displaySmall,
                    color = OnvoTheme.colors.onSurface,
                )
            }
        }

        // ─── Menu items in RN's canonical order. RN does NOT include
        // QR Identity in the drawer (`leftMenu.jsx:101-138`); KMP previously
        // appended a 7th row — removed at task #117. ─────────────────────
        // RN spacing (`leftMenu.jsx`): `logoWrapper` is `position:absolute` at marginTop:50 and the
        // logo block is 100dp tall (the 80×100 wordmark box), so it ends at y=150 — exactly where the
        // in-flow `MenuSectionView` (marginTop:150) begins. The menu therefore sits FLUSH with the logo
        // block, with NO extra gap. KMP reserves the same 50 + 100dp in flow but ALSO added a `huge`
        // (40dp) spacer here, pushing the menu to y≈190 — the over-large header the parity pass flagged.
        // Removed so the menu starts at y=150 like RN.
        DrawerItem(
            icon = drawerIcons?.profile,
            label = "Profile",
            onClick = onProfileClicked,
        )
        DrawerItem(
            icon = drawerIcons?.premium,
            label = "Plus",
            labelColor = OnvoTheme.colors.premium,
            onClick = onPremiumClicked,
        )
        DrawerItem(
            icon = drawerIcons?.bookmarks,
            label = "Bookmarks",
            onClick = onBookmarksClicked,
        )
        DrawerItem(
            icon = drawerIcons?.settings,
            label = "Settings",
            onClick = onSettingsClicked,
        )
        DrawerItem(
            icon = drawerIcons?.policy,
            label = "Privacy Policy",
            onClick = onPolicyClicked,
        )
        DrawerItem(
            icon = drawerIcons?.support,
            label = "Support",
            onClick = onSupportClicked,
        )

        // ─── Airwave footer (RN `leftMenu.jsx:158-167`). ─────────────────
        // RN: the menu section has paddingBottom:25 before its bottom border, and the airwave
        // section sits paddingTop:10 below it — give the divider that breathing room on both sides.
        Spacer(Modifier.height(OnvoTheme.spacing.xxl))
        HorizontalDivider(color = OnvoTheme.colors.border)
        Spacer(Modifier.height(OnvoTheme.spacing.sm))
        AirwaveRow(
            icon = drawerIcons?.airwave,
            onClick = onAirwaveClicked,
        )

        // ─── User-info footer (RN `leftMenu.jsx:168-181`).
        // Pushed to the bottom — Spacer absorbs the remainder of the column.
        Spacer(Modifier.weight(1f))
        if (currentUser != null) {
            Row(
                // RN parity (`leftMenu.jsx:26-28, 106`): tapping the footer account row
                // opens the signed-in user's profile. The logout IconButton inside
                // consumes its own taps.
                Modifier
                    .fillMaxWidth()
                    // M21: the row is the tap target (nested avatar stays decorative/null) — label it.
                    .clickable(onClickLabel = "Open your profile", role = Role.Button, onClick = onProfileClicked)
                    // RN userInfo marginBottom:65 — sit clear above the home indicator.
                    .padding(bottom = OnvoTheme.spacing.giant),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(OnvoTheme.spacing.lg),
            ) {
                Box(
                    Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .background(OnvoTheme.colors.surfaceVariant),
                ) {
                    AsyncImage(
                        model = currentUser.user.avatarUrl,
                        contentDescription = null,
                        modifier = Modifier.size(50.dp).clip(CircleShape),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        currentUser.user.fullName.ifBlank { currentUser.user.username },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = OnvoTheme.colors.onSurface,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                    // RN MenuUsername: same 16sp as the name at 0.5 opacity (was a tiny 12sp grey caption).
                    Text(
                        "@${currentUser.user.username}",
                        fontSize = 16.sp,
                        color = OnvoTheme.colors.onSurface.copy(alpha = 0.5f),
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = OnvoTheme.spacing.xs),
                    )
                }
                IconButton(onClick = onLogoutClicked) {
                    Icon(
                        Icons.AutoMirrored.Filled.ExitToApp,
                        contentDescription = "Log out",
                        tint = OnvoTheme.colors.onSurface,
                    )
                }
            }
        }
    }
}

/**
 * RN parity (`leftMenu.jsx:159-167`): footer "Airwave / Music discovery" row
 * with a 26dp leading icon, two stacked labels in the center, and a 24dp
 * rotated chevron on the right at 25% opacity. Falls back to a labeled row
 * when [icon] is null (preview / tests).
 */
@Composable
private fun AirwaveRow(
    icon: DrawableResource?,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(OnvoTheme.spacing.pillH)
                .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Image(
                painter = painterResource(icon),
                contentDescription = null,
                // RN parity: every drawer glyph is tinted `mainColor` (white). The migrated menu/
                // airwave PNGs are black, so without this tint they vanish on the black drawer.
                colorFilter = ColorFilter.tint(OnvoTheme.colors.onSurface),
                modifier = Modifier.size(26.dp),
            )
        } else {
            Spacer(Modifier.size(26.dp))
        }
        Column(
            // 20dp icon→text gap, aligning the Airwave icon with the menu rows above (RN buttonMenu).
            modifier =
                Modifier
                    .weight(1f)
                    .padding(start = OnvoTheme.spacing.xl),
        ) {
            Text(
                "Airwave",
                fontSize = 19.sp,
                color = OnvoTheme.colors.onSurface,
            )
            Text(
                "Music discovery",
                fontSize = 12.sp,
                color = OnvoTheme.colors.onSurface.copy(alpha = 0.5f),
            )
        }
        // RN parity (`leftMenu.jsx:165`, `arrowRight`): a right-pointing chevron at the trailing
        // edge, tinted white at 25% opacity, signalling the row navigates onward.
        Icon(
            Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = OnvoTheme.colors.onSurface.copy(alpha = 0.25f),
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun DrawerItem(
    icon: DrawableResource?,
    label: String,
    onClick: () -> Unit,
    labelColor: androidx.compose.ui.graphics.Color = OnvoTheme.colors.onSurface,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                // RN buttonMenu rows have NO per-row horizontal padding — they sit flush in the
                // drawer's 25dp container, so the icon column aligns with the logo + footer avatar.
                // Removing the old 16dp pad fixes the double-indent. Icon→label gap is RN's 20dp.
                .height(OnvoTheme.spacing.pillH)
                .clickable(onClick = onClick)
                .padding(bottom = OnvoTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(OnvoTheme.spacing.xl),
    ) {
        if (icon != null) {
            Image(
                painter = painterResource(icon),
                contentDescription = null,
                // RN parity: every drawer glyph is tinted `mainColor` (white). The migrated menu/
                // airwave PNGs are black, so without this tint they vanish on the black drawer.
                colorFilter = ColorFilter.tint(OnvoTheme.colors.onSurface),
                modifier = Modifier.size(26.dp),
            )
        } else {
            Spacer(Modifier.size(26.dp))
        }
        Text(
            label,
            fontSize = 19.sp,
            color = labelColor,
        )
    }
}

@Composable
private fun RenderRoute(
    route: OnvoRoute,
    push: (OnvoRoute) -> Unit,
    pop: () -> Unit,
    onOpenDrawer: () -> Unit,
    currentUserAvatar: String?,
    storiesViewModel: StoriesViewModel,
    musicPlayerViewModel: MusicPlayerViewModel,
    onPublishedHome: () -> Unit,
    onMessageSentHome: () -> Unit,
) {
    val interactions: me.onvo.domain.feature.feed.PostInteractionStore = koinInject()
    fun details(messageId: String) = PostDetails(messageId, interactions.posts.value[messageId]?.threadId)
    fun reply(messageId: String) = Reply(messageId, interactions.posts.value[messageId]?.threadId)
    when (route) {
        Home ->
            HomeRoot(
                onPostClicked = { push(details(it)) },
                onAuthorClicked = { push(Profile(userId = it)) },
                onComposeClicked = { push(SendBox()) },
                onPhotoClicked = { push(SendBox(initialTool = "photo")) },
                onDrawingClicked = { push(SendBox(initialTool = "draw")) },
                onQuotePost = { push(SendBox(quotePostId = it)) },
                onAddStoryClicked = { push(AddStory) },
                onStoryClicked = { authorId -> push(StoryViewer(authorId = authorId)) },
                onReportClicked = { push(Report(targetId = it)) },
                onOpenDrawer = onOpenDrawer,
                onOpenPremium = { push(Premium) },
                avatarUrl = currentUserAvatar,
                storiesViewModel = storiesViewModel,
            )
        Discovery ->
            DiscoveryRoot(
                onQuotePost = { push(SendBox(quotePostId = it)) },
                onPostClicked = { push(details(it)) },
                onAuthorClicked = { push(Profile(userId = it)) },
                onReportClicked = { push(Report(targetId = it)) },
            )
        DirectMessages -> me.onvo.ui.feature.messages.DirectMessagesRoot(onBack = pop,
            onOpen = { id, username -> push(DirectThread(id, username)) })
        is DirectThread -> me.onvo.ui.feature.messages.DirectThreadRoot(route.userId, route.username, onBack = pop,
            onProfile = { push(Profile(userId = route.userId)) })
        Messages ->
            MessagesRoot(
                onAnswerMessage = { push(SendBox(inboxMessageId = it)) },
                onConversationClicked = { push(Conversation(userId = it)) },
                onSentAnswer = { push(PostDetails(null, it)) },
                onReportQuestion = { push(Report(it)) },
                onProfileClicked = { push(Profile(userId = it)) },
                onUpgradeClicked = { push(Premium) },
                onInboxRulesClicked = { push(SettingsInbox) },
                // RN `PostQoute` → tap the quote preview to open the quoted message's thread.
                onOpenThread = { push(details(it)) },
            )
        Notifications ->
            NotificationsRoot(
                onOpen = { destination -> push(destination.toRoute()) },
            )
        Search -> SearchRoot(onProfileClicked = { push(Profile(userId = it)) })
        is PostDetails ->
            PostDetailsRoot(
                postId = route.postId,
                threadId = route.threadId,
                onQuotePost = { push(SendBox(quotePostId = it)) },
                onReplyClicked = { id, canonicalThread -> push(Reply(id, canonicalThread ?: interactions.posts.value[id]?.threadId)) },
                onBack = pop,
                onAuthorClicked = { push(Profile(userId = it)) },
                onReportClicked = { push(Report(targetId = it)) },
                // RN parity: tapping a parent or reply opens ITS thread (navigate deeper).
                onPostClicked = { push(details(it)) },
                currentUserAvatarUrl = currentUserAvatar,
            )
        is Profile ->
            me.onvo.ui.feature.profile.ProfileRoot(
                userId = route.userId,
                username = route.username,
                onQuotePost = { push(SendBox(quotePostId = it)) },
                onMyComments = { push(MyComments) },
                onDirectMessage = { id, username -> push(DirectThread(id, username)) },
                onMessageClicked = { push(SendBox(toUserId = it)) },
                onFollowersClicked = { uid, showFollowing ->
                    push(Followers(userId = uid, showFollowing = showFollowing))
                },
                // RN parity: the self-profile gear button AND the action sheet's "Edit profile" row both
                // open the full-screen editor (RN's gear → ProfileModal). Settings lives in the drawer.
                onEditProfile = { push(ProfileEdit) },
                // RN `Linking.openURL(item.d)` opens external URLs in the system browser.
                // KMP routes through the existing in-app [Browser] destination for parity.
                onOpenExternalUrl = { url -> push(Browser(url = url)) },
                onBack = pop,
                onComposeClicked = { push(SendBox()) },
                onAuthorClicked = { push(Profile(userId = it)) },
                onReplyClicked = { push(reply(it)) },
                onReportClicked = { id, type -> push(Report(targetId = id, targetType = type)) },
                // RN parity: tapping a profile thread opens its detail (same as Home). Sync back to
                // Profile/Home is automatic via the shared PostInteractionStore; back pops to Profile.
                onPostClicked = { push(details(it)) },
            )
        is Followers ->
            me.onvo.ui.feature.profile.ProfilePeopleRoot(
                userId = route.userId,
                showFollowing = route.showFollowing,
                onProfileClicked = { push(Profile(userId = it)) },
                onBack = pop,
            )
        MyComments -> me.onvo.ui.feature.profile.MyCommentsRoot(onBack = pop, onConversation = { messageId, threadId -> push(PostDetails(messageId, threadId)) })
        Bookmarks -> BookmarksRoot(onPostClicked = { push(details(it)) })
        Settings ->
            SettingsRoot(
                onNavigateProfile = { push(ProfileEdit) },
                onNavigateAccount = { push(SettingsYourAccount) },
                onNavigateSafety = { push(SettingsSafety) },
                onNavigateInbox = { push(SettingsInbox) },
                onNavigateNotifications = { push(SettingsNotifications) },
                onBack = pop,
            )
        SettingsYourAccount ->
            YourAccountRoot(
                onBack = pop,
                onNavigateUsername = { push(UsernameEdit) },
                onNavigateEmail = { push(EmailEdit) },
                onNavigatePhone = { push(PhoneEdit) },
                onNavigatePassword = { push(PasswordEdit) },
            )
        SettingsSafety -> SafetyRoot(onBack = pop)
        SettingsInbox -> InboxRulesRoot(onBack = pop)
        SettingsNotifications -> NotificationPrefsRoot(onBack = pop)
        ProfileEdit -> ProfileEditRoot(onBack = pop)
        UsernameEdit -> UsernameEditRoot(onBack = pop)
        PasswordEdit -> PasswordEditRoot(onBack = pop)
        EmailEdit -> EmailEditRoot(onBack = pop)
        PhoneEdit -> PhoneEditRoot(onBack = pop)
        IdQr ->
            QrIdentityRoot(
                onClose = pop,
                onOpenQrCard = { push(QrCard) },
            )
        QrCard -> QrCardRoot(onClose = pop)
        Premium -> PremiumRoot(onClose = pop)
        is SendBox ->
            SendBoxRoot(
                toUserId = route.toUserId,
                replyToPostId = route.replyToPostId,
                threadId = route.threadId,
                quotePostId = route.quotePostId,
                inboxMessageId = route.inboxMessageId,
                initialTool = route.initialTool,
                onPublished = { onPublishedHome() },
                onMessageSent = onMessageSentHome,
                onClose = pop,
                onDrawClicked = { push(BoardDrawing) },
                onCodeClicked = { push(Coder) },
            )
        // RN parity: tapping an inbox row opens the SendBox composer for that
        // recipient — there is no chat-thread viewer in RN. The `Conversation`
        // route is kept for back-compat with callers that already use it.
        is Conversation ->
            SendBoxRoot(
                toUserId = route.userId,
                replyToPostId = null,
                onMessageSent = onMessageSentHome,
                onClose = pop,
                onDrawClicked = { push(BoardDrawing) },
                onCodeClicked = { push(Coder) },
            )
        is Reply ->
            SendBoxRoot(
                toUserId = null,
                replyToPostId = route.targetId,
                threadId = route.threadId,
                onClose = pop,
                onDrawClicked = { push(BoardDrawing) },
                onCodeClicked = { push(Coder) },
            )
        is NotificationInboxMessage ->
            me.onvo.ui.feature.notifications.NotificationInboxRoot(
                messageId = route.messageId, onBack = pop,
                onReport = { push(Report(it, me.onvo.domain.repository.ReportTarget.Message)) },
                onAnswer = { push(SendBox(inboxMessageId = it)) },
                onProfile = { push(Profile(userId = it)) },
                onPost = { push(details(it)) }, onUpgrade = { push(Premium) },
            )
        is NotificationStory ->
            me.onvo.ui.feature.notifications.NotificationStoryRoot(
                storyId = route.storyId, onBack = pop, viewModel = storiesViewModel,
                onReport = { push(Report(it, me.onvo.domain.repository.ReportTarget.Story)) },
                onProfile = { pop(); push(Profile(userId = it)) },
            )
        is StoryViewer ->
            StoryViewerHost(
                authorId = route.authorId,
                startIndex = route.startIndex,
                onClose = pop,
                onReport = { storyId -> push(Report(targetId = storyId, targetType = me.onvo.domain.repository.ReportTarget.Story)) },
                // RN parity (`StoriesHeader.jsx:29` → openProfile): close the viewer, open the author.
                onOpenProfile = { authorId ->
                    pop()
                    push(Profile(userId = authorId))
                },
                viewModel = storiesViewModel,
            )
        AddStory ->
            AddStoryRoot(
                onClose = pop,
                // Publish the created story to the shell-scoped StoriesViewModel (RN's setSelf) so it
                // shows in the home strip as the viewer's own ring the moment the modal closes.
                onStoryCreated = {
                    storiesViewModel.onIntent(
                        me.onvo.presentation.feature.generic.StoriesContract.Intent
                            .StoryCreated(it),
                    )
                },
            )
        PlayerFullScreen -> MusicPlayerRoot(onClose = pop, viewModel = musicPlayerViewModel)
        Music ->
            MusicSearchRoot(
                onClose = pop,
                onTrackPicked = {
                    // TODO: pipe selected TrackPreview to SendBox / now-playing queue
                    pop()
                },
            )
        Movies -> MoviesRoot(onClose = pop)
        BoardDrawing -> SendBoxRoot(toUserId = null, replyToPostId = null, initialTool = "draw", onClose = pop, onPublished = { onPublishedHome() })
        is Browser -> BrowserRoot(url = route.url, onClose = pop)
        is Report -> ReportRoot(targetId = route.targetId, targetType = route.targetType, onClose = pop)
        Coder -> CoderRoot(onClose = pop)
        Auth, Onboarding, Login, Signup, ForgotPassword -> Unit
        is LoginPassword -> Unit // SignedOutGraph handles this — never appears in SignedIn back stack
        // Canonical iOS routes — wired to existing screens until the 5-tab iOS shell PR lands.
        Timeline ->
            RenderRoute(
                Home,
                push,
                pop,
                onOpenDrawer,
                currentUserAvatar,
                storiesViewModel,
                musicPlayerViewModel,
                onPublishedHome,
                onMessageSentHome,
            )
        Discover ->
            RenderRoute(
                Discovery,
                push,
                pop,
                onOpenDrawer,
                currentUserAvatar,
                storiesViewModel,
                musicPlayerViewModel,
                onPublishedHome,
                onMessageSentHome,
            )
        Inbox ->
            RenderRoute(
                Messages,
                push,
                pop,
                onOpenDrawer,
                currentUserAvatar,
                storiesViewModel,
                musicPlayerViewModel,
                onPublishedHome,
                onMessageSentHome,
            )
        ProfileTab ->
            RenderRoute(
                Profile(),
                push,
                pop,
                onOpenDrawer,
                currentUserAvatar,
                storiesViewModel,
                musicPlayerViewModel,
                onPublishedHome,
                onMessageSentHome,
            )
        is Thread ->
            RenderRoute(
                PostDetails(postId = route.messageId, threadId = route.postId),
                push,
                pop,
                onOpenDrawer,
                currentUserAvatar,
                storiesViewModel,
                musicPlayerViewModel,
                onPublishedHome,
                onMessageSentHome,
            )
        is Category -> PlaceholderScreen(route.slug, onBack = pop)
        is Question ->
            RenderRoute(
                NotificationInboxMessage(route.messageId),
                push,
                pop,
                onOpenDrawer,
                currentUserAvatar,
                storiesViewModel,
                musicPlayerViewModel,
                onPublishedHome,
                onMessageSentHome,
            )
        SettingsEditProfile -> ProfileEditRoot(onBack = pop)
        SettingsAccount ->
            RenderRoute(
                SettingsYourAccount,
                push,
                pop,
                onOpenDrawer,
                currentUserAvatar,
                storiesViewModel,
                musicPlayerViewModel,
                onPublishedHome,
                onMessageSentHome,
            )
        SettingsBlockedWords,
        SettingsBlockedAccounts,
        -> SafetyRoot(onBack = pop)
        SettingsQuietHours -> NotificationPrefsRoot(onBack = pop)
        SettingsAutoArchive -> InboxRulesRoot(onBack = pop)
        SettingsSessions,
        SettingsOgLinkCard,
        SettingsDeleteAccount,
        ProfileTheme,
        ProfileCharm,
        ->
            RenderRoute(
                Settings,
                push,
                pop,
                onOpenDrawer,
                currentUserAvatar,
                storiesViewModel,
                musicPlayerViewModel,
                onPublishedHome,
                onMessageSentHome,
            )
        Subscription -> PremiumRoot(onClose = pop)
        TrendingDrawings ->
            RenderRoute(
                Discovery,
                push,
                pop,
                onOpenDrawer,
                currentUserAvatar,
                storiesViewModel,
                musicPlayerViewModel,
                onPublishedHome,
                onMessageSentHome,
            )
        SettingsChangePassword -> PasswordEditRoot(onBack = pop)
        OnvoLink -> QrCardRoot(onClose = pop)
        Compose ->
            RenderRoute(
                SendBox(),
                push,
                pop,
                onOpenDrawer,
                currentUserAvatar,
                storiesViewModel,
                musicPlayerViewModel,
                onPublishedHome,
                onMessageSentHome,
            )
        is AnswerQuestion ->
            RenderRoute(
                SendBox(inboxMessageId = route.messageId),
                push,
                pop,
                onOpenDrawer,
                currentUserAvatar,
                storiesViewModel,
                musicPlayerViewModel,
                onPublishedHome,
                onMessageSentHome,
            )
        is QuotePost ->
            RenderRoute(
                SendBox(quotePostId = route.postId),
                push,
                pop,
                onOpenDrawer,
                currentUserAvatar,
                storiesViewModel,
                musicPlayerViewModel,
                onPublishedHome,
                onMessageSentHome,
            )
        is AskQuestion ->
            RenderRoute(
                SendBox(toUserId = route.recipientId),
                push,
                pop,
                onOpenDrawer,
                currentUserAvatar,
                storiesViewModel,
                musicPlayerViewModel,
                onPublishedHome,
                onMessageSentHome,
            )
        is StoryDeepLink ->
            RenderRoute(
                NotificationStory(route.storyId),
                push,
                pop,
                onOpenDrawer,
                currentUserAvatar,
                storiesViewModel,
                musicPlayerViewModel,
                onPublishedHome,
                onMessageSentHome,
            )
    }
}

@Composable
private fun PlaceholderScreen(
    label: String,
    onBack: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().background(OnvoTheme.colors.background).padding(OnvoTheme.spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.size(OnvoTheme.spacing.giant))
        Text(label, color = OnvoTheme.colors.onSurface, style = OnvoTheme.typography.titleMedium)
        Spacer(Modifier.size(OnvoTheme.spacing.md))
        TextButton(onClick = onBack) { Text("Back", color = OnvoTheme.colors.accent) }
    }
}

/**
 * RN parity (`navigations/modalsConfig.js:42-78`): the set of routes whose
 * `presentation: 'modal'` ships a slide-up sheet transition (with iOS using
 * `transparentModal` for the same effect). In KMP we map the same routes to
 * a [androidx.compose.animation.slideInVertically] enter spec. Everything
 * else fades in/out as the default RN stack transition would.
 *
 * Note that [SendBox], [Conversation], and [Reply] all push the same
 * [me.onvo.ui.feature.misc.SendBoxRoot] composable but only the Reply +
 * Conversation routes correspond to RN's `ReplyModal` / `InboxModal` which
 * carry `slide_from_bottom`; the bare `SendBox` is the public-composer entry
 * point and we treat it as modal too because it is presented as a sheet from
 * the home composer.
 */
private fun isModalRoute(route: OnvoRoute): Boolean = when (route) {
    Compose,
    is AnswerQuestion,
    is QuotePost,
    is AskQuestion,
    is StoryDeepLink,
    is Conversation,
    is Reply,
    is SendBox,
    is StoryViewer,
    is NotificationStory,
    AddStory,
    PlayerFullScreen,
    Premium,
    Coder,
    is Browser,
    BoardDrawing,
    Music,
    Movies,
    is Report,
    -> true
    else -> false
}

/*
 * Horizontal-swipe-right dismiss gesture matching RN's
 * `RootNavigator.jsx:23,33` `fullScreenGestureEnabled: true`. Threshold is
 * 100 dp of cumulative drag to the right before the gesture commits; lower
 * thresholds caused accidental pops in testing when the user scrolled a
 * horizontally-paged tab.
 *
 * Compose Desktop ships no touch-style swipe — `detectHorizontalDragGestures`
 * still compiles but only fires for trackpad / mouse drag events, so this is
 * effectively a no-op on Desktop. Once mobile KMP targets are wired in this
 * gesture will provide the iOS-equivalent edge swipe. TODO: replace with an
 * iOS-native `EdgePanGesture` once `iosMain` exists if the threshold turns
 * out to fight Compose's own scroll consumers.
 */

/**
 * Composable factory for the right-swipe pop modifier used above. Returns a
 * [Modifier] that listens for horizontal drags via Material's [draggable]
 * primitive (which works on every Compose target including Desktop, even
 * though Desktop has no real touch swipe — trackpad / mouse drag still
 * triggers it). The threshold is 100 dp of cumulative rightward movement;
 * a single pop fires per gesture by latching `accumulated` to negative
 * infinity after firing.
 */
@Composable
private fun rememberSwipeBackModifier(
    enabled: Boolean,
    onSwipeBack: () -> Unit,
): Modifier {
    if (!enabled) return Modifier
    val density = androidx.compose.ui.platform.LocalDensity.current
    val thresholdPx = with(density) { 100.dp.toPx() }
    val accumulated = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val state =
        rememberDraggableState { delta ->
            if (delta > 0f) {
                accumulated.floatValue += delta
                if (accumulated.floatValue >= thresholdPx) {
                    accumulated.floatValue = -Float.MAX_VALUE
                    onSwipeBack()
                }
            }
        }
    return Modifier.draggable(
        orientation = Orientation.Horizontal,
        state = state,
        onDragStarted = { accumulated.floatValue = 0f },
        onDragStopped = { accumulated.floatValue = 0f },
    )
}
