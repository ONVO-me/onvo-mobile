package me.onvo.ui.feature.profile

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.FrontHand
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.ui.ExperimentalNativraUiApi
import io.github.nativra.ui.dropdown.AdaptiveDropDown
import io.github.nativra.ui.dropdown.AdaptiveDropDownItem
import io.github.nativra.ui.dropdown.AdaptiveDropDownSection
import io.github.nativra.ui.navigation.AdaptiveTopBar
import io.github.nativra.ui.navigation.UIKitUIBarButtonItem
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator
import io.github.nativra.ui.sheet.AdaptiveBottomSheet
import io.github.nativra.ui.sheet.rememberAdaptiveSheetState
import io.github.nativra.ui.uikit.UIKitImage
import kotlin.math.roundToInt
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.profile.User
import me.onvo.domain.repository.ReportTarget
import me.onvo.domain.repository.StatusRepository
import me.onvo.domain.repository.StoriesRepository
import me.onvo.platform.system.Clipboard
import me.onvo.platform.system.ShareSheet
import me.onvo.presentation.feature.profile.ProfileContract
import me.onvo.presentation.feature.profile.ProfileViewModel
import me.onvo.ui.common.Avatar
import me.onvo.ui.common.EmptyArt
import me.onvo.ui.common.EmptyStateView
import me.onvo.ui.common.ErrorStateView
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.Refreshable
import me.onvo.ui.common.SkeletonThreadCard
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.autoDirection
import me.onvo.ui.common.tr
import me.onvo.ui.common.trNow
import me.onvo.ui.feature.compose.AskComposer
import me.onvo.ui.feature.home.ThreadCard
import me.onvo.ui.feature.media.AvatarViewer
import me.onvo.ui.feature.media.imageViewerDialogProperties
import me.onvo.ui.feature.qr.OnvoLinkRoot
import me.onvo.ui.feature.share.ShareSheet as OnvoShareSheet
import me.onvo.ui.feature.share.ShareSheetKind
import me.onvo.ui.feature.social.ReportSheet
import me.onvo.ui.feature.stories.StoryViewerScreen
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * User profile screen (iOS `ProfileView.swift` parity).
 *
 * Used both as the root Profile tab ([isRoot] = true, [idOrUsername] = null) and as a pushed
 * profile route ([idOrUsername] = numeric id or `@username`).
 *
 * Navigation callbacks are hoisted so shell wires them to Nav3 / routes; built-in overlays
 * (`AvatarViewer`, `StoryViewerScreen`, `AskComposer`, and optional fallback sheets for
 * `FollowList`, `OnvoLinkRoot`, `ShareSheet`, `ReportSheet`) work seamlessly out of the box.
 */
@Composable
fun ProfileRoot(
    idOrUsername: String?,
    isRoot: Boolean = false,
    onBack: () -> Unit = {},
    onOpenThread: (postId: String, messageId: String?) -> Unit = { _, _ -> },
    onOpenProfile: (usernameOrId: String) -> Unit = {},
    onDirectMessage: (userId: String, username: String) -> Unit = { _, _ -> },
    onOpenEditProfile: (User) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenAppearance: () -> Unit = {},
    onOpenOnvoLink: (() -> Unit)? = null,
    onShareProfile: ((User) -> Unit)? = null,
    onReport: ((targetId: String, target: ReportTarget) -> Unit)? = null,
    onOpenExternalUrl: (String) -> Unit = {},
    onSignOut: () -> Unit = {},
    onOpenFollowers: ((userId: String, showFollowing: Boolean) -> Unit)? = null,
    viewModel: ProfileViewModel = koinViewModel(),
    storiesRepository: StoriesRepository = koinInject(),
) {
    val cleanTarget = idOrUsername?.trim()?.takeIf { it.isNotEmpty() }
    val resolvedUserId = cleanTarget?.takeIf { it.all(Char::isDigit) }
    val resolvedUsername = cleanTarget?.takeIf { !it.all(Char::isDigit) }?.removePrefix("@")

    ProfileScreenContent(
        userId = resolvedUserId,
        username = resolvedUsername,
        isRoot = isRoot,
        onBack = onBack,
        onOpenThread = onOpenThread,
        onOpenProfile = onOpenProfile,
        onDirectMessage = onDirectMessage,
        onOpenEditProfile = onOpenEditProfile,
        onOpenSettings = onOpenSettings,
        onOpenAppearance = onOpenAppearance,
        onOpenOnvoLink = onOpenOnvoLink,
        onShareProfile = onShareProfile,
        onReport = onReport,
        onOpenExternalUrl = onOpenExternalUrl,
        onSignOut = onSignOut,
        onOpenFollowers = onOpenFollowers,
        viewModel = viewModel,
        storiesRepository = storiesRepository,
    )
}

/**
 * Legacy compatibility overload keeping existing `OnvoNavHost` and screenshot-harness callers
 * compiling cleanly while shell migrates to the new iOS-parity [ProfileRoot] signature.
 */
@Deprecated(
    message = "Use ProfileRoot(idOrUsername, isRoot, ...) instead",
    replaceWith = ReplaceWith("ProfileRoot(idOrUsername = userId ?: username, onBack = onBack)"),
)
@Composable
fun ProfileRoot(
    userId: String?,
    username: String?,
    onMessageClicked: (String) -> Unit,
    onFollowersClicked: (String, Boolean) -> Unit = { _, _ -> },
    onEditProfile: () -> Unit = {},
    onOpenExternalUrl: (String) -> Unit = {},
    onBack: () -> Unit = {},
    onComposeClicked: () -> Unit = {},
    onAuthorClicked: (String) -> Unit = {},
    onReplyClicked: (String) -> Unit = {},
    onReportClicked: (String, ReportTarget) -> Unit = { _, _ -> },
    onPostClicked: (String) -> Unit = {},
    onQuotePost: (String) -> Unit = {},
    onMyComments: () -> Unit = {},
    onDirectMessage: (String, String) -> Unit = { _, _ -> },
    viewModel: ProfileViewModel = koinViewModel(),
    shareSheet: ShareSheet = koinInject(),
    clipboard: Clipboard = koinInject(),
) {
    // Keep unused legacy params referenced so callers stay binary/source-compatible.
    @Suppress("UNUSED_EXPRESSION")
    listOf(onMessageClicked, onComposeClicked, onReplyClicked, onQuotePost, onMyComments, shareSheet, clipboard)

    ProfileScreenContent(
        userId = userId,
        username = username,
        isRoot = false,
        onBack = onBack,
        onOpenThread = { postId, _ -> onPostClicked(postId) },
        onOpenProfile = onAuthorClicked,
        onDirectMessage = onDirectMessage,
        onOpenEditProfile = { onEditProfile() },
        onOpenSettings = onEditProfile,
        onOpenAppearance = {},
        onOpenOnvoLink = null,
        onShareProfile = null,
        onReport = onReportClicked,
        onOpenExternalUrl = onOpenExternalUrl,
        onSignOut = {},
        onOpenFollowers = onFollowersClicked,
        viewModel = viewModel,
        storiesRepository = koinInject(),
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalNativraUiApi::class)
@Composable
private fun ProfileScreenContent(
    userId: String?,
    username: String?,
    isRoot: Boolean,
    onBack: () -> Unit,
    onOpenThread: (postId: String, messageId: String?) -> Unit,
    onOpenProfile: (usernameOrId: String) -> Unit,
    onDirectMessage: (userId: String, username: String) -> Unit,
    onOpenEditProfile: (User) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenOnvoLink: (() -> Unit)?,
    onShareProfile: ((User) -> Unit)?,
    onReport: ((targetId: String, target: ReportTarget) -> Unit)?,
    onOpenExternalUrl: (String) -> Unit,
    onSignOut: () -> Unit,
    onOpenFollowers: ((userId: String, showFollowing: Boolean) -> Unit)?,
    viewModel: ProfileViewModel,
    storiesRepository: StoriesRepository,
    statusRepository: StatusRepository = koinInject(),
) {
    val appStatus by statusRepository.status.collectAsStateWithLifecycle()
    val statusUserId = appStatus?.user?.id
    val statusUsername = appStatus?.user?.username

    LaunchedEffect(storiesRepository) {
        viewModel.bindStoriesRepository(storiesRepository)
    }
    LaunchedEffect(statusUserId, statusUsername, isRoot) {
        viewModel.updateSelfIdentity(
            currentUserId = statusUserId,
            currentUsername = statusUsername,
            isRootTab = isRoot,
        )
    }
    LaunchedEffect(userId, username) {
        viewModel.updateSelfIdentity(
            currentUserId = statusUserId,
            currentUsername = statusUsername,
            isRootTab = isRoot,
        )
        viewModel.onIntent(ProfileContract.Intent.Open(userId = userId, username = username))
    }

    val state by viewModel.state.collectAsStateWithLifecycle()
    val user = state.user

    var menuExpanded by remember { mutableStateOf(false) }
    var showStoryViewer by remember { mutableStateOf(false) }
    var showAvatarViewer by remember { mutableStateOf(false) }
    var showAsk by remember { mutableStateOf(false) }
    var showShareSheet by remember { mutableStateOf(false) }
    var showOnvoLink by remember { mutableStateOf(false) }
    var reportRequest by remember { mutableStateOf<Pair<String, ReportTarget>?>(null) }
    var followSheetTab by remember { mutableStateOf<Boolean?>(null) }

    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            is ProfileContract.Effect.ShowError -> {
                ToastCenter.error(effect.message ?: trNow("toast.networkError"))
            }
            is ProfileContract.Effect.NavigateToConversation -> showAsk = true
            ProfileContract.Effect.NavigateToCompose -> Unit
            is ProfileContract.Effect.ShareUrl -> {
                if (onShareProfile != null) onShareProfile(user) else showShareSheet = true
            }
            is ProfileContract.Effect.NavigateToFollowers -> {
                if (onOpenFollowers != null) {
                    onOpenFollowers(effect.userId, effect.showFollowing)
                } else {
                    followSheetTab = effect.showFollowing
                }
            }
            ProfileContract.Effect.NavigateToEditProfile -> onOpenEditProfile(user)
            is ProfileContract.Effect.OpenExternalUrl -> onOpenExternalUrl(effect.url)
        }
    }

    val navTitle =
        if (state.loadState is ProfileContract.LoadState.Loaded && user.id.isNotBlank()) {
            user.fullName.ifBlank { "@${user.username}" }
        } else {
            ""
        }

    val triggerShare: () -> Unit = {
        if (user.id.isNotBlank()) {
            if (onShareProfile != null) onShareProfile(user) else showShareSheet = true
        }
    }
    val triggerOnvoLink: () -> Unit = {
        if (onOpenOnvoLink != null) onOpenOnvoLink() else showOnvoLink = true
    }
    val triggerReport: (String, ReportTarget) -> Unit = { targetId, target ->
        if (onReport != null) onReport(targetId, target) else reportRequest = targetId to target
    }

    val idTitle = tr("id.title")
    val shareProfileTitle = tr("share.profileTitle")
    val settingsTitle = tr("settings.title")
    val appearanceTheme = tr("appearance.theme")
    val signOutLabel = tr("shell.signOut")
    val blockLabel = tr(if (state.isBlockedOrMuted) "profile.unblock" else "profile.block")
    val reportLabel = tr("profile.report")
    val backLabel = tr("common.back")
    val moreLabel = tr("common.more")

    val iosMenuPrimary: List<AdaptiveDropDownItem> =
        if (state.isSelf) {
            listOf(
                AdaptiveDropDownItem(
                    title = idTitle,
                    iosIcon = UIKitImage.SystemName("qrcode"),
                    onClick = triggerOnvoLink,
                ),
                AdaptiveDropDownItem(
                    title = shareProfileTitle,
                    iosIcon = UIKitImage.SystemName("square.and.arrow.up"),
                    onClick = triggerShare,
                ),
                AdaptiveDropDownItem(
                    title = settingsTitle,
                    iosIcon = UIKitImage.SystemName("gearshape"),
                    onClick = onOpenSettings,
                ),
                AdaptiveDropDownItem(
                    title = appearanceTheme,
                    iosIcon = UIKitImage.SystemName("slider.horizontal.3"),
                    onClick = onOpenAppearance,
                ),
            )
        } else {
            buildList {
                add(
                    AdaptiveDropDownItem(
                        title = shareProfileTitle,
                        iosIcon = UIKitImage.SystemName("square.and.arrow.up"),
                        onClick = triggerShare,
                    ),
                )
                if (user.id.isNotBlank()) {
                    add(
                        AdaptiveDropDownItem(
                            title = blockLabel,
                            iosIcon =
                                UIKitImage.SystemName(
                                    if (state.isBlockedOrMuted) "hand.raised.slash" else "hand.raised",
                                ),
                            onClick = { viewModel.onIntent(ProfileContract.Intent.ToggleMute) },
                        ),
                    )
                    add(
                        AdaptiveDropDownItem(
                            title = reportLabel,
                            iosIcon = UIKitImage.SystemName("flag"),
                            isDestructive = true,
                            onClick = { triggerReport(user.id, ReportTarget.User) },
                        ),
                    )
                }
            }
        }

    val iosMenuSections: List<AdaptiveDropDownSection> =
        if (state.isSelf) {
            listOf(
                AdaptiveDropDownSection(items = iosMenuPrimary),
                AdaptiveDropDownSection(
                    items =
                        listOf(
                            AdaptiveDropDownItem(
                                title = signOutLabel,
                                iosIcon = UIKitImage.SystemName("rectangle.portrait.and.arrow.right"),
                                isDestructive = true,
                                onClick = onSignOut,
                            ),
                        ),
                ),
            )
        } else {
            emptyList()
        }

    Scaffold(
        containerColor = OnvoColor.systemGroupedBackground,
        topBar = {
            AdaptiveTopBar(
                title = {
                    Text(
                        text = navTitle,
                        style = OnvoFont.headline,
                        color = OnvoColor.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    if (!isRoot) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = backLabel,
                                tint = OnvoColor.label,
                            )
                        }
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(
                                imageVector = Icons.Filled.MoreHoriz,
                                contentDescription = moreLabel,
                                tint = OnvoColor.label,
                            )
                        }
                        AdaptiveDropDown(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            iosItems = if (state.isSelf) emptyList() else iosMenuPrimary,
                            iosSections = iosMenuSections,
                        ) {
                            if (state.isSelf) {
                                ProfileMenuRow(
                                    label = idTitle,
                                    icon = Icons.Filled.QrCode2,
                                    onClick = {
                                        menuExpanded = false
                                        triggerOnvoLink()
                                    },
                                )
                                ProfileMenuRow(
                                    label = shareProfileTitle,
                                    icon = Icons.Filled.IosShare,
                                    onClick = {
                                        menuExpanded = false
                                        triggerShare()
                                    },
                                )
                                ProfileMenuRow(
                                    label = settingsTitle,
                                    icon = Icons.Filled.Settings,
                                    onClick = {
                                        menuExpanded = false
                                        onOpenSettings()
                                    },
                                )
                                ProfileMenuRow(
                                    label = appearanceTheme,
                                    icon = Icons.Filled.Tune,
                                    onClick = {
                                        menuExpanded = false
                                        onOpenAppearance()
                                    },
                                )
                                HorizontalDivider(color = OnvoColor.separator, thickness = 0.5.dp)
                                ProfileMenuRow(
                                    label = signOutLabel,
                                    icon = Icons.AutoMirrored.Filled.Logout,
                                    destructive = true,
                                    onClick = {
                                        menuExpanded = false
                                        onSignOut()
                                    },
                                )
                            } else {
                                ProfileMenuRow(
                                    label = shareProfileTitle,
                                    icon = Icons.Filled.IosShare,
                                    onClick = {
                                        menuExpanded = false
                                        triggerShare()
                                    },
                                )
                                if (user.id.isNotBlank()) {
                                    ProfileMenuRow(
                                        label = blockLabel,
                                        icon = Icons.Filled.FrontHand,
                                        onClick = {
                                            menuExpanded = false
                                            viewModel.onIntent(ProfileContract.Intent.ToggleMute)
                                        },
                                    )
                                    ProfileMenuRow(
                                        label = reportLabel,
                                        icon = Icons.Filled.Flag,
                                        destructive = true,
                                        onClick = {
                                            menuExpanded = false
                                            triggerReport(user.id, ReportTarget.User)
                                        },
                                    )
                                }
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = OnvoColor.systemGroupedBackground),
                iosTitle = navTitle,
                iosLeadingItems =
                    if (isRoot) {
                        emptyList()
                    } else {
                        listOf(
                            UIKitUIBarButtonItem.image(
                                image = UIKitImage.SystemName("chevron.backward"),
                                onClick = onBack,
                            ),
                        )
                    },
                iosTrailingItems =
                    listOf(
                        UIKitUIBarButtonItem.withMenu(
                            image = UIKitImage.SystemName("ellipsis"),
                            menuItems = if (state.isSelf) emptyList() else iosMenuPrimary,
                            menuSections = iosMenuSections,
                        ),
                    ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
        ) {
            when (val loadState = state.loadState) {
                ProfileContract.LoadState.Loading -> {
                    AdaptiveCircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = OnvoColor.brand,
                    )
                }

                ProfileContract.LoadState.NotFound -> {
                    EmptyStateView(
                        art = EmptyArt.Profile,
                        title = tr("profile.notFound.title"),
                        message = tr("profile.notFound.message"),
                    )
                }

                is ProfileContract.LoadState.Failed -> {
                    ErrorStateView(
                        retry = { viewModel.load(userId, username, refreshing = false) },
                        message = loadState.message,
                    )
                }

                ProfileContract.LoadState.Loaded -> {
                    if (user.id.isNotBlank()) {
                        ProfileLoadedContent(
                            state = state,
                            onRefresh = { viewModel.onIntent(ProfileContract.Intent.Refresh) },
                            onOpenStory = { showStoryViewer = true },
                            onOpenAvatar = { showAvatarViewer = true },
                            onOpenFollowers = { showFollowing ->
                                if (onOpenFollowers != null) {
                                    onOpenFollowers(user.id, showFollowing)
                                } else {
                                    followSheetTab = showFollowing
                                }
                            },
                            onOpenEditProfile = { onOpenEditProfile(user) },
                            onShareProfile = triggerShare,
                            onFollowToggle = { viewModel.onIntent(ProfileContract.Intent.FollowToggle) },
                            onOpenAsk = { showAsk = true },
                            onDirectMessage = { onDirectMessage(user.id, user.username) },
                            onOpenExternalUrl = onOpenExternalUrl,
                            onOpenThread = onOpenThread,
                            onOpenProfile = onOpenProfile,
                            onLike = { viewModel.onIntent(ProfileContract.Intent.LikeToggled(it)) },
                            onBookmark = { viewModel.onIntent(ProfileContract.Intent.BookmarkToggled(it)) },
                            onRepost = { viewModel.onIntent(ProfileContract.Intent.RepostToggled(it)) },
                            onDeleteThread = { viewModel.onIntent(ProfileContract.Intent.RemoveThread(it)) },
                            onUpdateThread = { viewModel.onIntent(ProfileContract.Intent.UpdateThread(it)) },
                            onRetryPosts = { viewModel.onIntent(ProfileContract.Intent.RetryThreads) },
                            onLoadMore = { viewModel.onIntent(ProfileContract.Intent.LoadMore) },
                        )
                    }
                }
            }
        }
    }

    // Full-screen AvatarViewer overlay
    if (showAvatarViewer && user.id.isNotBlank()) {
        AvatarViewer(
            url = user.avatarUrl,
            name = user.fullName.ifBlank { user.username },
            onDismiss = { showAvatarViewer = false },
        )
    }

    // Full-screen StoryViewerScreen from the profile story ring
    if (showStoryViewer && state.hasActiveStory) {
        Dialog(
            onDismissRequest = { showStoryViewer = false },
            properties = imageViewerDialogProperties(),
        ) {
            StoryViewerScreen(
                seed = state.stories,
                startGroupIndex = 0,
                onDismiss = { showStoryViewer = false },
                onOpenProfile = { targetUsername ->
                    showStoryViewer = false
                    onOpenProfile(targetUsername)
                },
                onReport = { storyId ->
                    showStoryViewer = false
                    triggerReport(storyId, ReportTarget.Story)
                },
            )
        }
    }

    // Ask composer (wraps its own AdaptiveBottomSheet per feed-compose contract)
    if (showAsk && user.id.isNotBlank()) {
        AskComposer(
            recipientId = user.id,
            recipientName = user.username,
            onDismiss = { showAsk = false },
        )
    }

    // Built-in ShareSheet fallback when host does not intercept onShareProfile
    if (showShareSheet && user.id.isNotBlank()) {
        OnvoShareSheet(
            url = "https://onvo.me/${user.username}",
            onDismiss = { showShareSheet = false },
            kind = ShareSheetKind.Profile,
            text = "@${user.username}",
            avatarUrl = user.avatarUrl,
            displayName = user.fullName.ifBlank { user.username },
            username = user.username,
            verified = user.isVerified,
            bodyText = user.bio.ifBlank { null },
            plusActive = state.plusActive,
        )
    }

    // Built-in ReportSheet fallback when host does not intercept onReport
    reportRequest?.let { (targetId, target) ->
        ReportSheet(
            target = target,
            targetId = targetId,
            onDismiss = { reportRequest = null },
        )
    }

    // Built-in FollowList sheet (reloads profile on dismiss, matching ProfileView.swift L79)
    followSheetTab?.let { initialFollowing ->
        val sheetState = rememberAdaptiveSheetState(skipPartiallyExpanded = true)
        AdaptiveBottomSheet(
            onDismissRequest = {
                followSheetTab = null
                viewModel.onIntent(ProfileContract.Intent.Refresh)
            },
            adaptiveSheetState = sheetState,
            containerColor = OnvoColor.systemGroupedBackground,
        ) {
            FollowList(
                userId = user.id,
                username = user.username,
                initialFollowing = initialFollowing,
                onOpenProfile = { target ->
                    followSheetTab = null
                    onOpenProfile(target)
                },
                onDismiss = {
                    followSheetTab = null
                    viewModel.onIntent(ProfileContract.Intent.Refresh)
                },
            )
        }
    }

    // Built-in OnvoLink overlay when host does not provide a dedicated route callback
    if (showOnvoLink) {
        Dialog(
            onDismissRequest = { showOnvoLink = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            OnvoLinkRoot(onBack = { showOnvoLink = false })
        }
    }
}

@Composable
private fun ProfileMenuRow(
    label: String,
    icon: ImageVector,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val tint = if (destructive) OnvoColor.destructive else OnvoColor.label
    DropdownMenuItem(
        text = { Text(text = label, style = OnvoFont.body, color = tint) },
        leadingIcon = { Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp)) },
        onClick = onClick,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileLoadedContent(
    state: ProfileContract.State,
    onRefresh: () -> Unit,
    onOpenStory: () -> Unit,
    onOpenAvatar: () -> Unit,
    onOpenFollowers: (showFollowing: Boolean) -> Unit,
    onOpenEditProfile: () -> Unit,
    onShareProfile: () -> Unit,
    onFollowToggle: () -> Unit,
    onOpenAsk: () -> Unit,
    onDirectMessage: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    onOpenThread: (postId: String, messageId: String?) -> Unit,
    onOpenProfile: (String) -> Unit,
    onLike: (String) -> Unit,
    onBookmark: (String) -> Unit,
    onRepost: (String) -> Unit,
    onDeleteThread: (String) -> Unit,
    onUpdateThread: (Post) -> Unit,
    onRetryPosts: () -> Unit,
    onLoadMore: () -> Unit,
) {
    val user = state.user
    val listState = rememberLazyListState()

    Refreshable(
        isRefreshing = state.isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(
                    start = OnvoSpacing.md,
                    end = OnvoSpacing.md,
                    bottom = OnvoSpacing.xl,
                ),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            item(key = "profile_header") {
                ProfileHeader(
                    state = state,
                    onOpenStory = onOpenStory,
                    onOpenAvatar = onOpenAvatar,
                    onOpenFollowers = onOpenFollowers,
                    onOpenEditProfile = onOpenEditProfile,
                    onShareProfile = onShareProfile,
                    onFollowToggle = onFollowToggle,
                    onOpenAsk = onOpenAsk,
                    onDirectMessage = onDirectMessage,
                    onOpenExternalUrl = onOpenExternalUrl,
                )
            }

            when {
                state.isBlockedOrMuted && !state.isSelf -> {
                    item(key = "blocked_notice") {
                        ProfileStateCard(
                            icon = Icons.Filled.FrontHand,
                            tint = OnvoColor.systemGray,
                            title = tr("profile.blocked"),
                            message = tr("profile.blockedThreads"),
                            boxed = true,
                        )
                    }
                }

                state.isLocked -> {
                    item(key = "private_locked") {
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(OnvoSpacing.lg),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = OnvoColor.secondaryLabel,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(OnvoSpacing.sm))
                            Text(
                                text = tr(if (user.followRequested) "privacy.pending" else "privacy.locked"),
                                style = OnvoFont.subheadline,
                                color = OnvoColor.secondaryLabel,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }

                else -> {
                    items(state.posts, key = { it.id }) { post ->
                        ThreadCard(
                            post = post,
                            isOwn = state.isSelf,
                            onOpenThread = onOpenThread,
                            onOpenProfile = onOpenProfile,
                            onLike = { onLike(post.id) },
                            onBookmark = { onBookmark(post.id) },
                            onRepost = { onRepost(post.id) },
                            onDeleted = { onDeleteThread(post.id) },
                            onUpdated = onUpdateThread,
                        )
                    }

                    when {
                        state.postsFailed -> {
                            item(key = "posts_retry") {
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    TextButton(onClick = onRetryPosts) {
                                        Text(
                                            text = tr("timeline.retry"),
                                            style = OnvoFont.subheadline.copy(fontWeight = FontWeight.Medium),
                                            color = OnvoColor.brand,
                                        )
                                    }
                                }
                            }
                        }

                        state.hasMore -> {
                            // Single mounted footer during pagination (matches ProfileView.swift L147-150).
                            item(key = "posts_load_more") {
                                LaunchedEffect(state.posts.size, state.hasMore) {
                                    onLoadMore()
                                }
                                Box(
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 36.dp)
                                            .padding(vertical = OnvoSpacing.sm),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    AdaptiveCircularProgressIndicator(color = OnvoColor.brand)
                                }
                            }
                        }

                        state.posts.isEmpty() -> {
                            item(key = "posts_empty_or_skeleton") {
                                if (state.postsLoading) {
                                    SkeletonThreadCard()
                                } else {
                                    ProfileStateCard(
                                        icon = Icons.Outlined.Forum,
                                        tint = OnvoColor.brand,
                                        title = tr("profile.noThreads"),
                                        message =
                                            tr(
                                                if (state.isSelf) {
                                                    "profile.noThreads.hintYou"
                                                } else {
                                                    "profile.noThreads.hintOther"
                                                },
                                            ),
                                        boxed = false,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileHeader(
    state: ProfileContract.State,
    onOpenStory: () -> Unit,
    onOpenAvatar: () -> Unit,
    onOpenFollowers: (showFollowing: Boolean) -> Unit,
    onOpenEditProfile: () -> Unit,
    onShareProfile: () -> Unit,
    onFollowToggle: () -> Unit,
    onOpenAsk: () -> Unit,
    onDirectMessage: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
) {
    val user = state.user
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = OnvoSpacing.xs)
                .padding(top = OnvoSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ProfileAvatarSlot(
                user = user,
                hasActiveStory = state.hasActiveStory,
                allStoriesSeen = state.allStoriesSeen,
                onTapStory = onOpenStory,
                onOpenAvatar = onOpenAvatar,
            )
            ProfileStatsRow(
                user = user,
                locked = state.isLocked,
                onFollowersClick = { onOpenFollowers(false) },
                onFollowingClick = { onOpenFollowers(true) },
                modifier = Modifier.weight(1f),
            )
        }

        ProfileIdentityBlock(
            user = user,
            plusActive = state.plusActive,
            onOpenExternalUrl = onOpenExternalUrl,
        )

        ProfileActionButtons(
            state = state,
            onOpenEditProfile = onOpenEditProfile,
            onShareProfile = onShareProfile,
            onFollowToggle = onFollowToggle,
            onOpenAsk = onOpenAsk,
            onDirectMessage = onDirectMessage,
            onOpenWeb = {
                if (user.username.isNotBlank()) {
                    onOpenExternalUrl("https://onvo.me/${user.username}")
                }
            },
        )
    }
}

/**
 * 82dp avatar slot (matches iOS `ProfileView.avatar`):
 * - Active story: 2.5dp ring (brand gradient unseen / tertiaryLabel seen) with 4dp gap INSIDE
 *   the 82dp slot (avatar shrinks to 74dp so layout never grows). Tap opens story; long-press
 *   opens `AvatarViewer`.
 * - No story: 82dp avatar; tap opens `AvatarViewer`.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProfileAvatarSlot(
    user: User,
    hasActiveStory: Boolean,
    allStoriesSeen: Boolean,
    onTapStory: () -> Unit,
    onOpenAvatar: () -> Unit,
) {
    val slotSize = 82.dp
    val displayName = user.fullName.ifBlank { user.username }

    if (hasActiveStory) {
        val gap = 4.dp
        val ringModifier =
            if (allStoriesSeen) {
                Modifier.border(width = 2.5.dp, color = OnvoColor.tertiaryLabel, shape = CircleShape)
            } else {
                Modifier.border(width = 2.5.dp, brush = OnvoColor.brandGradient, shape = CircleShape)
            }
        Box(
            modifier =
                Modifier
                    .size(slotSize)
                    .clip(CircleShape)
                    .then(ringModifier)
                    .combinedClickable(
                        role = Role.Button,
                        onClick = onTapStory,
                        onLongClick = onOpenAvatar,
                    )
                    .padding(gap),
            contentAlignment = Alignment.Center,
        ) {
            Avatar(
                url = user.avatarUrl,
                name = displayName,
                size = slotSize - gap * 2,
            )
        }
    } else {
        Box(
            modifier =
                Modifier
                    .size(slotSize)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onOpenAvatar),
            contentAlignment = Alignment.Center,
        ) {
            Avatar(
                url = user.avatarUrl,
                name = displayName,
                size = slotSize,
            )
        }
    }
}

@Composable
private fun ProfileStatsRow(
    user: User,
    locked: Boolean,
    onFollowersClick: () -> Unit,
    onFollowingClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProfileStatCell(
            value = formatCompactNumber(user.postsCount),
            label = tr("profile.threadsLabel"),
            enabled = false,
            onClick = null,
            modifier = Modifier.weight(1f),
        )
        ProfileStatCell(
            value = formatCompactDisplayCount(user.followersCount),
            label = tr("profile.followers"),
            enabled = !locked,
            onClick = onFollowersClick,
            modifier = Modifier.weight(1f),
        )
        ProfileStatCell(
            value = formatCompactDisplayCount(user.followingCount),
            label = tr("profile.following"),
            enabled = !locked,
            onClick = onFollowingClick,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ProfileStatCell(
    value: String,
    label: String,
    enabled: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val clickModifier =
        if (onClick != null) {
            Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        } else {
            Modifier
        }
    Column(
        modifier = modifier.then(clickModifier),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = value,
            style = OnvoFont.title3.copy(fontWeight = FontWeight.Bold),
            color = OnvoColor.label,
            maxLines = 1,
        )
        Text(
            text = label,
            style = OnvoFont.caption1,
            color = OnvoColor.secondaryLabel,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ProfileIdentityBlock(
    user: User,
    plusActive: Boolean,
    onOpenExternalUrl: (String) -> Unit,
) {
    val displayName = user.fullName.ifBlank { user.username }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = displayName,
                style = OnvoFont.title3.copy(fontWeight = FontWeight.Bold),
                color = OnvoColor.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (user.isVerified) {
                Icon(
                    imageVector = Icons.Filled.Verified,
                    contentDescription = null,
                    tint = OnvoColor.verified,
                    modifier = Modifier.size(18.dp),
                )
            }
            if (plusActive) {
                PlusBadge()
            }
        }

        Text(
            text = "@${user.username}",
            style = OnvoFont.subheadline,
            color = OnvoColor.secondaryLabel,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        if (user.bio.isNotBlank()) {
            Text(
                text = user.bio,
                style = OnvoFont.subheadline.autoDirection(),
                color = OnvoColor.label,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (user.socialLinks.isNotEmpty()) {
            SocialLinksGrid(
                links = user.socialLinks,
                onClick = onOpenExternalUrl,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun PlusBadge() {
    Box(
        modifier =
            Modifier
                .clip(RoundedCornerShape(OnvoRadius.pill))
                .background(OnvoColor.brandGradient)
                .padding(horizontal = 7.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = tr("profile.plusBadge"),
            style = OnvoFont.caption2.copy(fontWeight = FontWeight.Bold),
            color = Color.White,
            maxLines = 1,
        )
    }
}

@Composable
private fun ProfileActionButtons(
    state: ProfileContract.State,
    onOpenEditProfile: () -> Unit,
    onShareProfile: () -> Unit,
    onFollowToggle: () -> Unit,
    onOpenAsk: () -> Unit,
    onDirectMessage: () -> Unit,
    onOpenWeb: () -> Unit,
) {
    val user = state.user
    val pillShape = RoundedCornerShape(OnvoRadius.md)
    val softFill = OnvoColor.primary.copy(alpha = 0.07f)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.isSelf) {
            ProfileActionPill(
                title = tr("profile.edit"),
                filled = false,
                enabled = true,
                onClick = onOpenEditProfile,
                modifier = Modifier.weight(1f),
            )
            ProfileActionPill(
                title = tr("profile.share"),
                filled = true,
                enabled = true,
                onClick = onShareProfile,
                modifier = Modifier.weight(1f),
            )
        } else {
            val followKey =
                when {
                    user.followRequested -> "privacy.requested"
                    user.isFollowing -> "search.following"
                    else -> "search.follow"
                }
            val followHint = if (user.followRequested) tr("privacy.cancel") else null
            val followEnabled = !state.updatingFollow && !state.isActing && !state.isBlockedOrMuted

            ProfileActionPill(
                title = tr(followKey),
                filled = !user.isFollowing && !user.followRequested,
                enabled = followEnabled,
                accessibilityHint = followHint,
                onClick = onFollowToggle,
                modifier = Modifier.weight(1f),
            )
            ProfileActionPill(
                title = tr("profile.ask"),
                filled = false,
                enabled = !state.isBlockedOrMuted,
                onClick = onOpenAsk,
                modifier = Modifier.weight(1f),
            )
            if (!state.isBlockedOrMuted) {
                val dmLabel = tr("dm.message")
                Box(
                    modifier =
                        Modifier
                            .width(44.dp)
                            .height(38.dp)
                            .clip(pillShape)
                            .background(softFill)
                            .clickable(role = Role.Button, onClickLabel = dmLabel, onClick = onDirectMessage),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Email,
                        contentDescription = dmLabel,
                        tint = OnvoColor.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        // Compact "open on the web" button (46dp x 38dp, radius 11dp — matches ProfileView.swift L286).
        val openWebLabel = tr("profile.openWeb")
        Box(
            modifier =
                Modifier
                    .width(46.dp)
                    .height(38.dp)
                    .clip(pillShape)
                    .background(softFill)
                    .clickable(role = Role.Button, onClickLabel = openWebLabel, onClick = onOpenWeb),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Language,
                contentDescription = openWebLabel,
                tint = OnvoColor.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ProfileActionPill(
    title: String,
    filled: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accessibilityHint: String? = null,
) {
    val shape = RoundedCornerShape(OnvoRadius.md)
    val backgroundColor = if (filled) OnvoColor.brand else OnvoColor.primary.copy(alpha = 0.07f)
    val textColor = if (filled) Color.White else OnvoColor.primary

    Box(
        modifier =
            modifier
                .height(38.dp)
                .alpha(if (enabled) 1f else 0.5f)
                .clip(shape)
                .background(backgroundColor)
                .semantics {
                    if (!accessibilityHint.isNullOrBlank()) {
                        contentDescription = "$title, $accessibilityHint"
                    }
                }
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Icon in a 60dp tinted circle + headline + subheadline (matches iOS `ProfileView.stateCard`).
 * When [boxed] is true, wraps in a `ThreadCard`-matching surface ([OnvoColor.cardFill], radius [OnvoRadius.xl]).
 */
@Composable
private fun ProfileStateCard(
    icon: ImageVector,
    tint: Color,
    title: String,
    message: String?,
    boxed: Boolean,
) {
    val cardModifier =
        if (boxed) {
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(OnvoRadius.xl))
                .background(OnvoColor.cardFill)
        } else {
            Modifier.fillMaxWidth()
        }

    Column(
        modifier =
            cardModifier
                .padding(vertical = OnvoSpacing.xl, horizontal = OnvoSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        Box(
            modifier =
                Modifier
                    .padding(bottom = OnvoSpacing.xs)
                    .size(60.dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(26.dp),
            )
        }
        Text(
            text = title,
            style = OnvoFont.headline,
            color = OnvoColor.label,
            textAlign = TextAlign.Center,
        )
        if (!message.isNullOrBlank()) {
            Text(
                text = message,
                style = OnvoFont.subheadline,
                color = OnvoColor.secondaryLabel,
                textAlign = TextAlign.Center,
            )
        }
    }
}

internal fun formatCompactDisplayCount(raw: String): String {
    val trimmed = raw.trim()
    val numeric = trimmed.toLongOrNull() ?: return trimmed.ifEmpty { "0" }
    return formatCompactNumber(numeric)
}

internal fun formatCompactNumber(value: Int): String = formatCompactNumber(value.toLong())

internal fun formatCompactNumber(value: Long): String {
    val safe = value.coerceAtLeast(0L)
    return when {
        safe >= 1_000_000_000L -> formatScaled(safe / 1_000_000_000.0, "B")
        safe >= 1_000_000L -> formatScaled(safe / 1_000_000.0, "M")
        safe >= 1_000L -> formatScaled(safe / 1_000.0, "K")
        else -> safe.toString()
    }
}

private fun formatScaled(
    scaled: Double,
    suffix: String,
): String {
    val roundedTenths = (scaled * 10.0).roundToInt()
    val whole = roundedTenths / 10
    val tenth = roundedTenths % 10
    return if (tenth == 0 || whole >= 100) "$whole$suffix" else "$whole.$tenth$suffix"
}
