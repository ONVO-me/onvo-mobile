@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    io.github.nativra.ui.ExperimentalNativraUiApi::class,
)

package me.onvo.ui.feature.messages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.ui.dialog.AdaptiveAlertDialog
import io.github.nativra.ui.dialog.uikit.AlertDialogIosActionStyle
import io.github.nativra.ui.navigation.AdaptiveTopBar
import io.github.nativra.ui.navigation.UIKitUIBarButtonItem
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator
import io.github.nativra.ui.tabs.AdaptiveTabItem
import io.github.nativra.ui.tabs.AdaptiveTabRow
import io.github.nativra.ui.uikit.UIKitImage
import me.onvo.domain.feature.messaging.Conversation
import me.onvo.domain.feature.messaging.InboxTab
import me.onvo.domain.repository.ReportTarget
import me.onvo.presentation.feature.messages.InboxViewModel
import me.onvo.ui.common.EmptyArt
import me.onvo.ui.common.EmptyStateView
import me.onvo.ui.common.ErrorStateView
import me.onvo.ui.common.LocalOnvoStrings
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.Refreshable
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.resolve
import me.onvo.ui.common.tr
import me.onvo.ui.feature.compose.AnswerComposer
import me.onvo.ui.feature.share.ShareSheet
import me.onvo.ui.feature.share.ShareSheetKind
import me.onvo.ui.feature.social.ReportSheet
import me.onvo.ui.theme.GlassVariant
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing
import me.onvo.ui.theme.onvoGlassCircle
import me.onvo.ui.theme.pressScale
import org.koin.compose.viewmodel.koinViewModel

private const val WEB_BASE_URL = "https://onvo.me"

/**
 * Anonymous Q&A Inbox tab & single-question focus screen mirroring iOS `InboxView.swift`.
 *
 * Features:
 * - 3 segmented tabs (`Inbox`, `Archive`, `Sent`) with server counts and independent pagination.
 * - Focus mode when [focusMessageId] is provided (deep-linked question).
 * - Harm blur reveal, `AnswerComposer` (with post-dismiss `ShareSheet` staging), archive/unarchive/
 *   delete, real+guest blocking, and Plus-gated unsend + `SenderInfoSheet`.
 * - `markSeen` batches at 5 AND flushes remaining IDs on stop/dispose (fixes iOS bug #10).
 * - DM toolbar dot driven by `GET dms/unread/count` via `DirectMessagesUnreadStore`.
 */
@Composable
fun InboxRoot(
    focusMessageId: String? = null,
    onOpenDirectMessages: () -> Unit = {},
    onOpenInboxPrefs: () -> Unit = {},
    onOpenProfile: (usernameOrId: String) -> Unit = {},
    onOpenThread: (postId: String) -> Unit = {},
    onOpenPremium: () -> Unit = {},
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    viewModel: InboxViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val strings = LocalOnvoStrings.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val listState = rememberLazyListState()
    val pullState = rememberPullToRefreshState()

    var replyTarget by remember { mutableStateOf<Conversation?>(null) }
    var reportTarget by remember { mutableStateOf<Conversation?>(null) }
    var senderInfoTarget by remember { mutableStateOf<Conversation?>(null) }
    var deleteTarget by remember { mutableStateOf<Conversation?>(null) }
    var showShareProfile by remember { mutableStateOf(false) }
    var pendingSharePost by remember { mutableStateOf<InboxViewModel.SharePostPayload?>(null) }
    var activeSharePost by remember { mutableStateOf<InboxViewModel.SharePostPayload?>(null) }

    LaunchedEffect(focusMessageId) {
        viewModel.open(focusMessageId)
    }

    // Flush any remaining 1..4 buffered markSeen IDs on ON_STOP and composable dispose (iOS bug #10 fix).
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.flushPendingSeen()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.flushPendingSeen()
        }
    }

    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            is InboxViewModel.Effect.ShowError -> ToastCenter.error(effect.message.resolve(strings))
            is InboxViewModel.Effect.ShowSuccess -> ToastCenter.success(effect.message.resolve(strings))
            is InboxViewModel.Effect.StageSharePost -> pendingSharePost = effect.payload
            InboxViewModel.Effect.PlusActivated -> senderInfoTarget = null
        }
    }

    // Present post-answer ShareSheet AFTER AnswerComposer dismisses (mirrors iOS sheet staging).
    LaunchedEffect(replyTarget, pendingSharePost) {
        if (replyTarget == null && pendingSharePost != null) {
            activeSharePost = pendingSharePost
            pendingSharePost = null
        }
    }

    val nearTail by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            total > 0 && last >= total - 3
        }
    }
    LaunchedEffect(nearTail, state.activeTab, state.hasMore, state.sentHasMore) {
        if (nearTail) {
            if (state.activeTab == InboxTab.Sent) viewModel.loadMoreSent() else viewModel.loadMoreReceived()
        }
    }

    val title = tr("inbox.title")
    val prefsLabel = tr("settingsNav.inbox")
    val dmLabel = tr("dm.title")
    val backLabel = tr("common.back")
    val isFocusMode = focusMessageId != null
    val isRefreshing = if (state.activeTab == InboxTab.Sent) state.sentRefreshing else state.isRefreshing

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(OnvoColor.systemGroupedBackground),
    ) {
        Column(Modifier.fillMaxSize()) {
            AdaptiveTopBar(
                title = {
                    Text(
                        text = title,
                        style = OnvoFont.headline,
                        color = OnvoColor.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    if (isFocusMode && onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = backLabel,
                                tint = OnvoColor.label,
                            )
                        }
                    } else if (!isFocusMode) {
                        Box(
                            modifier = Modifier
                                .padding(start = OnvoSpacing.sm)
                                .size(34.dp)
                                .onvoGlassCircle(GlassVariant.Regular, diameter = 34.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onOpenInboxPrefs),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = prefsLabel,
                                tint = OnvoColor.label,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                },
                actions = {
                    if (!isFocusMode) {
                        Box(modifier = Modifier.padding(end = OnvoSpacing.sm)) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .onvoGlassCircle(GlassVariant.Regular, diameter = 34.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onOpenDirectMessages),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Send,
                                    contentDescription = dmLabel,
                                    tint = OnvoColor.label,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                            if (state.dmUnreadCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 1.dp, y = (-1).dp)
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(OnvoColor.brand),
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = OnvoColor.systemGroupedBackground,
                    titleContentColor = OnvoColor.label,
                ),
                iosTitle = title,
                iosLeadingItems = when {
                    isFocusMode && onBack != null -> listOf(
                        UIKitUIBarButtonItem(
                            image = UIKitImage.SystemName("chevron.backward"),
                            onClick = onBack,
                            accessibilityLabel = backLabel,
                        ),
                    )
                    !isFocusMode -> listOf(
                        UIKitUIBarButtonItem(
                            image = UIKitImage.SystemName("gearshape"),
                            onClick = onOpenInboxPrefs,
                            accessibilityLabel = prefsLabel,
                        ),
                    )
                    else -> emptyList()
                },
                iosTrailingItems = if (!isFocusMode) {
                    listOf(
                        UIKitUIBarButtonItem(
                            image = UIKitImage.SystemName(
                                if (state.dmUnreadCount > 0) "paperplane.fill" else "paperplane",
                            ),
                            onClick = onOpenDirectMessages,
                            accessibilityLabel = dmLabel,
                        ),
                    )
                } else {
                    emptyList()
                },
            )

            Box(Modifier.weight(1f).fillMaxWidth()) {
                Refreshable(
                    isRefreshing = isRefreshing,
                    onRefresh = viewModel::reload,
                    state = pullState,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = OnvoSpacing.lg,
                            end = OnvoSpacing.lg,
                            top = 6.dp,
                            bottom = if (isFocusMode) OnvoSpacing.xl else 88.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                    ) {
                        if (!isFocusMode) {
                            item(key = "__inbox_segments") {
                                val tabs = listOf(
                                    AdaptiveTabItem(
                                        label = tabLabel(tr("inbox.tab.inbox"), state.pendingInboxCount),
                                    ),
                                    AdaptiveTabItem(
                                        label = tabLabel(tr("inbox.tab.archive"), state.archivedCount),
                                    ),
                                    AdaptiveTabItem(
                                        label = tabLabel(tr("inbox.tab.sent"), state.sentCount),
                                    ),
                                )
                                AdaptiveTabRow(
                                    selectedTabIndex = state.activeTab.ordinal,
                                    tabs = tabs,
                                    onTabSelected = { idx ->
                                        InboxTab.entries.getOrNull(idx)?.let(viewModel::selectTab)
                                    },
                                    equalWidth = true,
                                    containerColor = OnvoColor.tertiarySystemFill,
                                    indicatorColor = OnvoColor.secondarySystemGroupedBackground,
                                    selectedContentColor = OnvoColor.label,
                                    unselectedContentColor = OnvoColor.secondaryLabel,
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                                )
                            }
                        }

                        if (state.activeTab == InboxTab.Sent) {
                            if (state.sentItems.isEmpty() && state.sentLoadedOnce && !state.sentLoading) {
                                item(key = "__sent_empty") {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().padding(top = OnvoSpacing.xxl),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (state.sentFailedMessage != null) {
                                            ErrorStateView(retry = viewModel::reload)
                                        } else {
                                            EmptyStateView(
                                                art = EmptyArt.Sent,
                                                title = tr("sent.sent"),
                                                message = tr("inbox.sentEmpty"),
                                            )
                                        }
                                    }
                                }
                            } else {
                                items(state.sentItems, key = { "sent_${it.id}" }) { sentItem ->
                                    SentQuestionCard(
                                        message = sentItem,
                                        plusActive = state.plusActive,
                                        onOpenThread = onOpenThread,
                                        onUnsend = { viewModel.unsend(sentItem) },
                                        onOpenPremium = onOpenPremium,
                                    )
                                }
                                if (state.sentLoadingMore) {
                                    item(key = "__sent_loading_more") {
                                        Box(
                                            modifier = Modifier.fillMaxWidth().padding(vertical = OnvoSpacing.md),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            AdaptiveCircularProgressIndicator(
                                                modifier = Modifier.size(22.dp),
                                                color = OnvoColor.brand,
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            if (state.items.isEmpty() && state.loadedOnce && !state.isLoading) {
                                item(key = "__received_empty") {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().padding(top = OnvoSpacing.xxl),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (state.failedMessage != null) {
                                            ErrorStateView(retry = viewModel::reload)
                                        } else {
                                            ReceivedEmptyState(
                                                isFocusMode = isFocusMode,
                                                isArchived = state.isArchivedMode,
                                                onShareProfile = { showShareProfile = true },
                                            )
                                        }
                                    }
                                }
                            } else {
                                items(state.items, key = { it.id }) { question ->
                                    LaunchedEffect(question.id, state.isArchivedMode) {
                                        if (!state.isArchivedMode) {
                                            viewModel.markSeen(question)
                                        }
                                    }

                                    val dismissState = rememberSwipeToDismissBoxState(
                                        confirmValueChange = { value ->
                                            if (value == SwipeToDismissBoxValue.EndToStart) {
                                                if (!isFocusMode) {
                                                    if (state.isArchivedMode) viewModel.unarchive(question)
                                                    else viewModel.archive(question)
                                                    true
                                                } else {
                                                    deleteTarget = question
                                                    false
                                                }
                                            } else {
                                                false
                                            }
                                        },
                                    )

                                    SwipeToDismissBox(
                                        state = dismissState,
                                        enableDismissFromStartToEnd = false,
                                        backgroundContent = {
                                            if (dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart) {
                                                val swipeBg = if (isFocusMode) {
                                                    OnvoColor.destructive
                                                } else {
                                                    OnvoColor.systemGray
                                                }
                                                val swipeText = when {
                                                    isFocusMode -> tr("inbox.delete")
                                                    state.isArchivedMode -> tr("inbox.unarchive")
                                                    else -> tr("inbox.archive")
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .clip(RoundedCornerShape(OnvoRadius.lg))
                                                        .background(swipeBg)
                                                        .padding(horizontal = OnvoSpacing.lg),
                                                    contentAlignment = Alignment.CenterEnd,
                                                ) {
                                                    Text(
                                                        text = swipeText,
                                                        style = OnvoFont.subheadline.copy(
                                                            fontWeight = FontWeight.SemiBold,
                                                        ),
                                                        color = Color.White,
                                                    )
                                                }
                                            } else {
                                                Box(Modifier.fillMaxSize())
                                            }
                                        },
                                    ) {
                                        ReceivedQuestionCard(
                                            question = question,
                                            guestAvatarUrl = state.guestAvatarUrl,
                                            isArchived = state.isArchivedMode,
                                            isFocusMode = isFocusMode,
                                            isBlocked = viewModel.isBlocked(question),
                                            canBlock = viewModel.canBlock(question),
                                            isHarmRevealed = question.id in state.revealedFlagged,
                                            onRevealHarm = { viewModel.revealFlagged(question.id) },
                                            onOpenProfile = onOpenProfile,
                                            onReply = { replyTarget = question },
                                            onSenderInfo = { senderInfoTarget = question },
                                            onToggleBlock = { viewModel.toggleBlock(question) },
                                            onArchiveToggle = {
                                                if (state.isArchivedMode) viewModel.unarchive(question)
                                                else viewModel.archive(question)
                                            },
                                            onReport = { reportTarget = question },
                                            onRequestDelete = { deleteTarget = question },
                                        )
                                    }
                                }
                                if (state.isLoadingMore) {
                                    item(key = "__received_loading_more") {
                                        Box(
                                            modifier = Modifier.fillMaxWidth().padding(vertical = OnvoSpacing.md),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            AdaptiveCircularProgressIndicator(
                                                modifier = Modifier.size(22.dp),
                                                color = OnvoColor.brand,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.showCenteredLoading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        AdaptiveCircularProgressIndicator(color = OnvoColor.brand)
                    }
                }
            }
        }

        // Floating brand-tinted glass Share Profile button (hidden in focus mode).
        if (!isFocusMode) {
            val fabInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = OnvoSpacing.lg, bottom = OnvoSpacing.md)
                    .size(58.dp)
                    .pressScale(fabInteraction)
                    .onvoGlassCircle(GlassVariant.Tinted(OnvoColor.brand), diameter = 58.dp)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = fabInteraction,
                        indication = null,
                        onClick = { showShareProfile = true },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Share,
                    contentDescription = tr("inbox.shareProfile"),
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }

    // Sheets & Dialogs
    replyTarget?.let { question ->
        AnswerComposer(
            question = question,
            onDismiss = { replyTarget = null },
            onPublished = { postId, answer ->
                viewModel.onQuestionAnswered(question, postId, answer)
                replyTarget = null
            },
        )
    }

    activeSharePost?.let { payload ->
        ShareSheet(
            url = "$WEB_BASE_URL/thread/${payload.postId}",
            onDismiss = { activeSharePost = null },
            kind = ShareSheetKind.Post,
            text = payload.answer,
            avatarUrl = state.currentAvatarUrl,
            displayName = state.currentDisplayName,
            username = state.currentUsername.takeIf { it.isNotBlank() },
            verified = state.currentIsVerified,
            bodyText = payload.answer,
            question = payload.question,
            guestAvatarUrl = state.guestAvatarUrl,
            plusActive = state.plusActive,
            onOpenPremium = {
                activeSharePost = null
                onOpenPremium()
            },
        )
    }

    if (showShareProfile) {
        ShareSheet(
            url = "$WEB_BASE_URL/${state.currentUsername}",
            onDismiss = { showShareProfile = false },
            kind = ShareSheetKind.Profile,
            text = if (state.currentUsername.isNotBlank()) "@${state.currentUsername}" else "",
            avatarUrl = state.currentAvatarUrl,
            displayName = state.currentDisplayName,
            username = state.currentUsername.takeIf { it.isNotBlank() },
            verified = state.currentIsVerified,
            guestAvatarUrl = state.guestAvatarUrl,
            plusActive = state.plusActive,
            onOpenPremium = {
                showShareProfile = false
                onOpenPremium()
            },
        )
    }

    senderInfoTarget?.let { message ->
        SenderInfoSheet(
            message = message,
            guestAvatarUrl = state.guestAvatarUrl,
            onDismiss = { senderInfoTarget = null },
            onOpenPremium = {
                senderInfoTarget = null
                onOpenPremium()
            },
        )
    }

    reportTarget?.let { message ->
        ReportSheet(
            target = ReportTarget.Message,
            targetId = message.id,
            onDismiss = { reportTarget = null },
        )
    }

    deleteTarget?.let { target ->
        AdaptiveAlertDialog(
            onConfirm = {
                deleteTarget = null
                viewModel.delete(target)
            },
            onDismiss = { deleteTarget = null },
            confirmText = tr("confirm.delete"),
            dismissText = tr("common.cancel"),
            title = tr("confirm.deleteQuestionTitle"),
            text = tr("confirm.deleteQuestionBody"),
            iosConfirmButtonStyle = AlertDialogIosActionStyle.Destructive,
            iosDismissButtonStyle = AlertDialogIosActionStyle.Cancel,
        )
    }
}

@Composable
private fun ReceivedEmptyState(
    isFocusMode: Boolean,
    isArchived: Boolean,
    onShareProfile: () -> Unit,
) {
    when {
        isFocusMode -> {
            EmptyStateView(
                art = EmptyArt.Inbox,
                title = tr("notif.unavailable"),
            )
        }
        isArchived -> {
            EmptyStateView(
                art = EmptyArt.Archive,
                title = tr("inbox.archiveEmpty"),
            )
        }
        else -> {
            EmptyStateView(
                art = EmptyArt.Inbox,
                title = tr("inbox.empty"),
                message = tr("inbox.emptyHint"),
                action = {
                    Button(
                        onClick = onShareProfile,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = OnvoColor.brand,
                            contentColor = Color.White,
                        ),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.Share,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(OnvoSpacing.sm))
                            Text(
                                text = tr("inbox.shareProfile"),
                                style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                            )
                        }
                    }
                },
            )
        }
    }
}

private fun tabLabel(
    base: String,
    count: Int,
): String = if (count > 0) "$base $count" else base
