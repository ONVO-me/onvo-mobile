package me.onvo.ui.feature.home.detail

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator
import me.onvo.domain.feature.feed.Post
import me.onvo.platform.system.Haptics
import me.onvo.presentation.feature.home.detail.ReplyEntry
import me.onvo.presentation.feature.home.detail.ThreadDetailContract.Effect
import me.onvo.presentation.feature.home.detail.ThreadDetailContract.Intent
import me.onvo.presentation.feature.home.detail.ThreadDetailViewModel
import me.onvo.presentation.feature.home.detail.ThreadLoadState
import me.onvo.presentation.feature.home.detail.ThreadViewerIdentity
import me.onvo.ui.common.LocalOnvoStrings
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.Refreshable
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.asString
import me.onvo.ui.common.resolve
import me.onvo.ui.common.tr
import me.onvo.ui.feature.home.PostActionCallbacks
import me.onvo.ui.feature.home.PostActionMenuButton
import me.onvo.ui.feature.home.PostActionsHost
import me.onvo.ui.feature.home.rememberPostActionsState
import me.onvo.ui.feature.social.PeopleListTab
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

private const val INITIAL_VISIBLE_REPLIES = 8
private const val REPLIES_PAGE_INCREMENT = 10

/**
 * Full thread screen matching iOS `ThreadDetailView.swift`:
 * full-bleed focused post, optional parent Q&A block + connector rail, depth-2 replies
 * (8 visible then +10) with pending reply retry/cancel, shared post action menu/host,
 * pinned reply bar with identity toggle, and hidden bottom tab bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThreadDetailRoot(
    postId: String,
    messageId: String?,
    onBack: () -> Unit,
    onOpenThread: (String, String?) -> Unit,
    onOpenProfile: (String) -> Unit,
) {
    val viewModel: ThreadDetailViewModel = koinViewModel()
    val haptics: Haptics = koinInject()
    val state by viewModel.state.collectAsState()
    val strings = LocalOnvoStrings.current
    val layoutDirection = LocalLayoutDirection.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val composerFocusRequester = remember { FocusRequester() }
    val postActionsState = rememberPostActionsState()

    var draft by rememberSaveable(postId) { mutableStateOf("") }
    var visibleReplies by rememberSaveable(postId) { mutableIntStateOf(INITIAL_VISIBLE_REPLIES) }

    LaunchedEffect(postId, messageId) {
        viewModel.onIntent(Intent.Load(postId = postId, focusMessageId = messageId))
    }

    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            is Effect.ShowError -> ToastCenter.error(effect.message.resolve(strings))
            Effect.FocusComposer -> composerFocusRequester.requestFocus()
        }
    }

    PostActionsHost(
        state = postActionsState,
        callbacks =
            PostActionCallbacks(
                onOpenProfile = onOpenProfile,
                onDeleted = { onBack() },
                onUpdated = { updated -> viewModel.onIntent(Intent.ApplyUpdatedPost(updated)) },
                onQuoted = { viewModel.onIntent(Intent.Refresh) },
                onMutedAuthor = { onBack() },
            ),
    )

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = OnvoColor.systemBackground,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            Column {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = tr("post.thread"),
                            style = OnvoFont.headline,
                            color = OnvoColor.label,
                            maxLines = 1,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            CupertinoIcon(
                                iconCode = CupertinoIcons.chevronBack,
                                size = 20.dp,
                                tint = OnvoColor.primary,
                                contentDescription = tr("common.back"),
                                modifier =
                                    Modifier.graphicsLayer {
                                        scaleX = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f
                                    },
                            )
                        }
                    },
                    actions = {
                        val answer = state.thread?.root
                        if (answer != null && answer.id.isNotBlank()) {
                            PostActionMenuButton(
                                post = answer,
                                isOwn = state.isOwnAnswer,
                                state = postActionsState,
                            )
                        }
                    },
                    colors =
                        TopAppBarDefaults.centerAlignedTopAppBarColors(
                            containerColor = OnvoColor.systemBackground,
                            scrolledContainerColor = OnvoColor.systemBackground,
                        ),
                )
                HorizontalDivider(thickness = 0.5.dp, color = OnvoColor.separator)
            }
        },
    ) { innerPadding ->
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(OnvoColor.systemBackground),
        ) {
            when (val loadState = state.loadState) {
                ThreadLoadState.Loading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        AdaptiveCircularProgressIndicator()
                    }
                }

                ThreadLoadState.Gone -> {
                    ThreadUnavailableState(
                        message = tr("notif.unavailable"),
                        onRetry = null,
                    )
                }

                is ThreadLoadState.Failed -> {
                    ThreadUnavailableState(
                        message = loadState.message.asString(),
                        onRetry = {
                            viewModel.onIntent(
                                Intent.Load(postId = postId, focusMessageId = messageId, force = true),
                            )
                        },
                    )
                }

                ThreadLoadState.Loaded -> {
                    val thread = state.thread
                    if (thread != null) {
                        val allEntries = state.replyEntries
                        val targetEntryId = state.targetEntryId
                        val targetPosition =
                            remember(allEntries, targetEntryId) {
                                if (targetEntryId == null) -1 else allEntries.indexOfFirst { it.id == targetEntryId }
                            }
                        val effectiveCount = maxOf(visibleReplies, targetPosition + 1)
                        val shownEntries = remember(allEntries, effectiveCount) { allEntries.take(effectiveCount) }
                        val shownIds = remember(shownEntries) { shownEntries.mapTo(HashSet(shownEntries.size)) { it.id } }
                        val leftoverPending =
                            remember(allEntries, shownIds) {
                                allEntries.filter { it.isPending && it.id !in shownIds }
                            }
                        val hiddenCount = (allEntries.size - shownEntries.size - leftoverPending.size).coerceAtLeast(0)
                        val listState = rememberLazyListState()

                        // Scroll to the focused or newly sent reply once the list has laid out.
                        LaunchedEffect(targetEntryId, shownEntries.size) {
                            if (targetEntryId == null) return@LaunchedEffect
                            val shownIndex = shownEntries.indexOfFirst { it.id == targetEntryId }
                            if (shownIndex < 0) return@LaunchedEffect
                            val headerItems = (if (thread.root.question != null) 1 else 0) + 1 + 1
                            listState.animateScrollToItem(index = headerItems + shownIndex)
                        }

                        val dismissKeyboardOnDrag =
                            remember(keyboardController) {
                                object : NestedScrollConnection {
                                    override fun onPreScroll(
                                        available: Offset,
                                        source: NestedScrollSource,
                                    ): Offset {
                                        if (source == NestedScrollSource.UserInput && available.y != 0f) {
                                            keyboardController?.hide()
                                        }
                                        return Offset.Zero
                                    }
                                }
                            }

                        Column(modifier = Modifier.fillMaxSize()) {
                            Refreshable(
                                isRefreshing = state.isRefreshing,
                                onRefresh = { viewModel.onIntent(Intent.Refresh) },
                                modifier = Modifier.fillMaxWidth().weight(1f),
                            ) {
                                LazyColumn(
                                    state = listState,
                                    modifier =
                                        Modifier
                                            .fillMaxSize()
                                            .nestedScroll(dismissKeyboardOnDrag)
                                            .animateContentSize(),
                                ) {
                                    val question = thread.root.question
                                    if (question != null) {
                                        item(key = "question-${question.id}") {
                                            QuestionBlock(
                                                question = question,
                                                onOpenProfile = onOpenProfile,
                                                onOpenThread = onOpenThread,
                                            )
                                        }
                                    }

                                    item(key = "focused-${thread.root.id}") {
                                        FocusedPost(
                                            answer = thread.root,
                                            replyCount = maxOf(thread.root.engagement.replyCount, thread.replies.size),
                                            onOpenProfile = onOpenProfile,
                                            onOpenThread = onOpenThread,
                                            onReply = {
                                                viewModel.onIntent(Intent.SetReplyingTo(null))
                                                composerFocusRequester.requestFocus()
                                            },
                                            onLike = {
                                                haptics.light()
                                                viewModel.onIntent(Intent.ToggleLike)
                                            },
                                            onBookmark = {
                                                haptics.light()
                                                viewModel.onIntent(Intent.ToggleBookmark)
                                            },
                                            onRepost = {
                                                haptics.light()
                                                viewModel.onIntent(Intent.ToggleRepost)
                                            },
                                            onLikers = {
                                                postActionsState.openInteractions(thread.root, PeopleListTab.Likes)
                                            },
                                            onReposters = {
                                                postActionsState.openInteractions(thread.root, PeopleListTab.Reposts)
                                            },
                                            onShare = {
                                                postActionsState.openShare(thread.root)
                                            },
                                        )
                                    }

                                    if (thread.replies.isNotEmpty() || state.pending.isNotEmpty()) {
                                        item(key = "replies-header") {
                                            Text(
                                                text = tr("thread.repliesCount", "count" to thread.replies.size),
                                                style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                                color = OnvoColor.secondaryLabel,
                                                modifier =
                                                    Modifier
                                                        .fillMaxWidth()
                                                        .padding(
                                                            start = OnvoSpacing.lg,
                                                            end = OnvoSpacing.lg,
                                                            top = OnvoSpacing.md,
                                                            bottom = OnvoSpacing.xs,
                                                        ),
                                            )
                                        }

                                        itemsIndexed(
                                            items = shownEntries,
                                            key = { _, entry -> entry.id },
                                        ) { index, entry ->
                                            val highlightColor =
                                                if (entry.id == targetEntryId) {
                                                    OnvoColor.brand.copy(alpha = 0.09f)
                                                } else {
                                                    Color.Transparent
                                                }
                                            Column(
                                                modifier =
                                                    Modifier
                                                        .fillMaxWidth()
                                                        .background(highlightColor),
                                            ) {
                                                if (index > 0 && entry.depth == 0) {
                                                    HorizontalDivider(
                                                        modifier = Modifier.padding(start = OnvoSpacing.lg),
                                                        thickness = 0.5.dp,
                                                        color = OnvoColor.separator,
                                                    )
                                                }
                                                ReplyEntryItem(
                                                    entry = entry,
                                                    viewer = state.viewer,
                                                    onOpenProfile = onOpenProfile,
                                                    onOpenThread = onOpenThread,
                                                    onReplyTo = { targetPost ->
                                                        viewModel.onIntent(Intent.SetReplyingTo(targetPost))
                                                    },
                                                    onRetryPending = { id ->
                                                        viewModel.onIntent(Intent.RetryPending(id))
                                                    },
                                                    onCancelPending = { id ->
                                                        viewModel.onIntent(Intent.CancelPending(id))
                                                    },
                                                )
                                            }
                                        }

                                        if (hiddenCount > 0) {
                                            item(key = "show-more-replies") {
                                                Box(
                                                    modifier =
                                                        Modifier
                                                            .fillMaxWidth()
                                                            .clickable {
                                                                visibleReplies = effectiveCount + REPLIES_PAGE_INCREMENT
                                                            }.padding(vertical = 12.dp),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Text(
                                                        text = "+ $hiddenCount",
                                                        style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                                        color = OnvoColor.brand,
                                                    )
                                                }
                                            }
                                        }

                                        itemsIndexed(
                                            items = leftoverPending,
                                            key = { _, entry -> "leftover-${entry.id}" },
                                        ) { _, entry ->
                                            Column(modifier = Modifier.fillMaxWidth()) {
                                                HorizontalDivider(
                                                    modifier = Modifier.padding(start = OnvoSpacing.lg),
                                                    thickness = 0.5.dp,
                                                    color = OnvoColor.separator,
                                                )
                                                ReplyEntryItem(
                                                    entry = entry,
                                                    viewer = state.viewer,
                                                    onOpenProfile = onOpenProfile,
                                                    onOpenThread = onOpenThread,
                                                    onReplyTo = { targetPost ->
                                                        viewModel.onIntent(Intent.SetReplyingTo(targetPost))
                                                    },
                                                    onRetryPending = { id ->
                                                        viewModel.onIntent(Intent.RetryPending(id))
                                                    },
                                                    onCancelPending = { id ->
                                                        viewModel.onIntent(Intent.CancelPending(id))
                                                    },
                                                )
                                            }
                                        }
                                    }

                                    item(key = "bottom-spacer") {
                                        Spacer(modifier = Modifier.height(OnvoSpacing.md))
                                    }
                                }
                            }

                            ThreadDetailComposer(
                                draft = draft,
                                onDraftChange = { draft = it },
                                isAnonymous = state.isAnonymousReply,
                                onToggleAnonymous = { anon ->
                                    viewModel.onIntent(Intent.SetAnonymousReply(anon))
                                },
                                replyingTo = state.replyingTo,
                                onClearReplyingTo = {
                                    viewModel.onIntent(Intent.SetReplyingTo(null))
                                },
                                isSending = state.isSending,
                                focusRequester = composerFocusRequester,
                                onSend = {
                                    val trimmed = draft.trim()
                                    if (trimmed.isNotEmpty() && !state.isSending) {
                                        draft = ""
                                        viewModel.onIntent(Intent.SendReply(trimmed))
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReplyEntryItem(
    entry: ReplyEntry,
    viewer: ThreadViewerIdentity,
    onOpenProfile: (String) -> Unit,
    onOpenThread: (String, String?) -> Unit,
    onReplyTo: (Post) -> Unit,
    onRetryPending: (String) -> Unit,
    onCancelPending: (String) -> Unit,
) {
    when (entry) {
        is ReplyEntry.Confirmed -> {
            ReplyRow(
                message = entry.post,
                depth = entry.depth,
                guestAvatarUrl = viewer.guestAvatarUrl,
                onOpenProfile = onOpenProfile,
                onOpenThread = onOpenThread,
                onReply = { onReplyTo(entry.post) },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.sm),
            )
        }

        is ReplyEntry.Pending -> {
            PendingReplyRow(
                pending = entry.pending,
                viewer = viewer,
                depth = entry.depth,
                onRetry = { onRetryPending(entry.pending.id) },
                onCancel = { onCancelPending(entry.pending.id) },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.sm),
            )
        }
    }
}

@Composable
private fun ThreadUnavailableState(
    message: String,
    onRetry: (() -> Unit)?,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(OnvoSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CupertinoIcon(
            iconCode = CupertinoIcons.exclamationmarkBubble,
            size = 44.dp,
            tint = OnvoColor.secondaryLabel,
        )
        Spacer(modifier = Modifier.height(OnvoSpacing.md))
        Text(
            text = message,
            style = OnvoFont.headline,
            color = OnvoColor.label,
            textAlign = TextAlign.Center,
        )
        if (onRetry != null) {
            Spacer(modifier = Modifier.height(OnvoSpacing.md))
            Text(
                text = tr("common.retry"),
                style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                color = OnvoColor.brand,
                modifier =
                    Modifier
                        .clickable(onClick = onRetry)
                        .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.sm),
            )
        }
    }
}
