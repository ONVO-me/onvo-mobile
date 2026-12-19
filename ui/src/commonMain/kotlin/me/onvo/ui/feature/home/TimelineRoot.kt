package me.onvo.ui.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import me.onvo.domain.events.AppEvent
import me.onvo.domain.events.AppEvents
import me.onvo.domain.repository.AppStatus
import me.onvo.domain.repository.ReportTarget
import me.onvo.domain.repository.StatusRepository
import me.onvo.presentation.feature.home.HomeContract
import me.onvo.presentation.feature.home.HomeViewModel
import me.onvo.presentation.feature.social.SuggestedUsersViewModel
import me.onvo.presentation.feature.stories.StoriesViewModel
import me.onvo.ui.common.EmptyArt
import me.onvo.ui.common.EmptyStateView
import me.onvo.ui.common.ErrorStateView
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.OnvoWordmark
import me.onvo.ui.common.Refreshable
import me.onvo.ui.common.SkeletonThreadCard
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.asString
import me.onvo.ui.common.resolve
import me.onvo.ui.common.tr
import me.onvo.ui.feature.compose.ComposeSheet
import me.onvo.ui.feature.social.ReportSheet
import me.onvo.ui.feature.social.SuggestedCarousel
import me.onvo.ui.feature.stories.StoriesRow
import me.onvo.ui.navigation.LocalHomeTabReselect
import me.onvo.ui.theme.GlassVariant
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoSpacing
import me.onvo.ui.theme.onvoGlass
import me.onvo.ui.theme.onvoGlassCircle
import me.onvo.ui.theme.pressScale
import org.koin.compose.viewmodel.koinViewModel

private val ComposeFabSize = 58.dp
private val HeaderBarHeight = 48.dp

/**
 * Home timeline screen matching iOS `TimelineView.swift`:
 * - Inline header bar: leading Bookmarks button, centered 38.dp [OnvoWordmark], trailing 34.dp glass Appearance button
 * - Pinned [StoriesRow] at top of scroll content (refreshed in parallel with pull-to-refresh)
 * - [SuggestedCarousel] injected at index 3
 * - [ThreadCard] feed with 8-card seen batching (flushed on dispose, reset on refresh) and retryable pagination
 * - Bottom-trailing floating 58.dp tinted glass compose button opening [ComposeSheet]
 */
@Composable
fun TimelineRoot(
    onOpenThread: (postId: String, messageId: String?) -> Unit,
    onOpenProfile: (usernameOrId: String) -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenPremium: () -> Unit = {},
    onOpenCompose: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = koinViewModel(),
    storiesViewModel: StoriesViewModel? = koinOrNull(),
    statusRepository: StatusRepository? = koinOrNull(),
    appEvents: AppEvents? = koinOrNull(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val statusFlow = remember(statusRepository) { statusRepository?.status ?: MutableStateFlow<AppStatus?>(null) }
    val status by statusFlow.collectAsStateWithLifecycle()
    val currentUserId = status?.user?.id
    val suggestedViewModel: SuggestedUsersViewModel? = koinOrNull()

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val actionsState = rememberPostActionsState()

    var showCompose by remember { mutableStateOf(false) }
    var reportStoryId by remember { mutableStateOf<String?>(null) }

    val homeReselect = LocalHomeTabReselect.current
    LaunchedEffect(homeReselect) {
        homeReselect?.collect {
            scope.launch { listState.animateScrollToItem(0) }
        }
    }

    LaunchedEffect(appEvents) {
        appEvents?.events?.collect { event ->
            when (event) {
                is AppEvent.ReplyAdded -> viewModel.onIntent(HomeContract.Intent.ReplyAdded(event.postId))
                AppEvent.RelationshipChanged -> storiesViewModel?.refresh()
                is AppEvent.PostDeleted -> viewModel.onIntent(HomeContract.Intent.PostDeleted(event.postId))
                else -> Unit
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { viewModel.onIntent(HomeContract.Intent.FlushSeen) }
    }

    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            is HomeContract.Effect.NavigateToPostDetails -> onOpenThread(effect.postId, effect.messageId)
            is HomeContract.Effect.NavigateToProfile -> onOpenProfile(effect.userId)
            HomeContract.Effect.NavigateToCompose -> {
                if (onOpenCompose != null) onOpenCompose() else showCompose = true
            }
            is HomeContract.Effect.ShowShareSheet -> {
                val post = state.posts.firstOrNull { it.threadId == effect.postId || it.id == effect.postId }
                if (post != null) actionsState.openShare(post)
            }
            is HomeContract.Effect.ShowError -> ToastCenter.error(effect.message.resolve())
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(OnvoColor.systemGroupedBackground),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            TimelineHeaderBar(
                onOpenBookmarks = onOpenBookmarks,
                onOpenAppearance = onOpenAppearance,
            )

            Refreshable(
                isRefreshing = state.isRefreshing,
                onRefresh = {
                    viewModel.onIntent(HomeContract.Intent.Refresh)
                    storiesViewModel?.refresh()
                },
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        top = OnvoSpacing.xs,
                        bottom = ComposeFabSize + OnvoSpacing.xl,
                    ),
                    verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                ) {
                    if (storiesViewModel != null) {
                        item(key = "timeline_stories_rail") {
                            StoriesRow(
                                onOpenProfile = onOpenProfile,
                                onReportStory = { storyId -> reportStoryId = storyId },
                                viewModel = storiesViewModel,
                            )
                        }
                    }

                    if (state.posts.isNotEmpty()) {
                        itemsIndexed(
                            items = state.posts,
                            key = { _, post -> post.id },
                        ) { index, post ->
                            LaunchedEffect(post.id, state.posts.size) {
                                viewModel.onIntent(HomeContract.Intent.CardAppeared(post.id))
                                if (index >= state.posts.lastIndex - 3) {
                                    viewModel.onIntent(HomeContract.Intent.LoadMore)
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
                                if (index == 3 && suggestedViewModel != null) {
                                    SuggestedCarousel(
                                        onOpenProfile = onOpenProfile,
                                        modifier = Modifier.padding(horizontal = OnvoSpacing.md),
                                        viewModel = suggestedViewModel,
                                    )
                                }

                                ThreadCard(
                                    post = post,
                                    isOwn = currentUserId != null && post.authorId == currentUserId,
                                    onOpenThread = onOpenThread,
                                    onOpenProfile = onOpenProfile,
                                    onLike = { viewModel.onIntent(HomeContract.Intent.LikeToggled(post.id)) },
                                    onBookmark = { viewModel.onIntent(HomeContract.Intent.BookmarkToggled(post.id)) },
                                    onRepost = { viewModel.onIntent(HomeContract.Intent.RepostToggled(post.id)) },
                                    onDeleted = { viewModel.onIntent(HomeContract.Intent.PostDeleted(post.id)) },
                                    onUpdated = { viewModel.onIntent(HomeContract.Intent.PostUpdated(it)) },
                                    onMutedAuthor = { viewModel.onIntent(HomeContract.Intent.AuthorMuted(it)) },
                                    actionsState = actionsState,
                                    modifier = Modifier.padding(horizontal = OnvoSpacing.md),
                                )
                            }
                        }

                        item(key = "timeline_footer") {
                            FeedPaginationFooter(
                                isLoadingMore = state.isLoadingMore,
                                loadMoreError = state.loadMoreError?.asString(),
                                showCaughtUp = !state.hasMore,
                                onRetry = { viewModel.onIntent(HomeContract.Intent.RetryLoadMore) },
                            )
                        }
                    } else if (state.error != null) {
                        item(key = "timeline_error") {
                            ErrorStateView(
                                retry = { viewModel.onIntent(HomeContract.Intent.Refresh) },
                                message = state.error?.asString(),
                            )
                        }
                    } else if (state.hasLoadedOnce) {
                        item(key = "timeline_empty") {
                            EmptyStateView(
                                art = EmptyArt.Timeline,
                                title = tr("timeline.empty"),
                                message = tr("timeline.emptyHint"),
                            )
                        }
                    } else {
                        items(count = 4, key = { "timeline_skeleton_$it" }) {
                            SkeletonThreadCard(
                                modifier = Modifier.padding(horizontal = OnvoSpacing.md),
                            )
                        }
                    }
                }
            }
        }

        // Bottom-trailing floating compose FAB (58x58 tinted glass circle, exact iOS parity).
        ComposeFloatingButton(
            onClick = {
                if (onOpenCompose != null) onOpenCompose() else showCompose = true
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = OnvoSpacing.lg, bottom = OnvoSpacing.md),
        )
    }

    if (showCompose) {
        ComposeSheet(
            onDismiss = { showCompose = false },
            onPosted = {
                showCompose = false
                viewModel.onIntent(HomeContract.Intent.Refresh)
            },
        )
    }

    reportStoryId?.let { storyId ->
        ReportSheet(
            target = ReportTarget.Story,
            targetId = storyId,
            onDismiss = { reportStoryId = null },
        )
    }

    PostActionsHost(
        state = actionsState,
        callbacks = PostActionCallbacks(
            onOpenProfile = onOpenProfile,
            onDeleted = { viewModel.onIntent(HomeContract.Intent.PostDeleted(it)) },
            onUpdated = { viewModel.onIntent(HomeContract.Intent.PostUpdated(it)) },
            onQuoted = { viewModel.onIntent(HomeContract.Intent.Refresh) },
            onMutedAuthor = { viewModel.onIntent(HomeContract.Intent.AuthorMuted(it)) },
            onOpenPremium = onOpenPremium,
        ),
    )
}

@Composable
private fun TimelineHeaderBar(
    onOpenBookmarks: () -> Unit,
    onOpenAppearance: () -> Unit,
) {
    val bookmarksLabel = tr("bookmarks.title")
    val appearanceLabel = tr("appearance.title")
    val appearanceInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .height(HeaderBarHeight)
            .padding(horizontal = OnvoSpacing.md),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .size(36.dp)
                .clip(CircleShape)
                .semantics {
                    contentDescription = bookmarksLabel
                    role = Role.Button
                }
                .clickable(onClick = onOpenBookmarks),
            contentAlignment = Alignment.Center,
        ) {
            CupertinoIcon(
                iconCode = CupertinoIcons.bookmark,
                size = 20.dp,
                tint = OnvoColor.primary,
                contentDescription = null,
            )
        }

        OnvoWordmark(
            modifier = Modifier
                .align(Alignment.Center)
                .height(38.dp),
            tint = OnvoColor.primary,
        )

        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .pressScale(appearanceInteraction)
                .onvoGlassCircle(variant = GlassVariant.Regular, diameter = 34.dp)
                .semantics {
                    contentDescription = appearanceLabel
                    role = Role.Button
                }
                .clickable(
                    interactionSource = appearanceInteraction,
                    indication = null,
                    onClick = onOpenAppearance,
                ),
            contentAlignment = Alignment.Center,
        ) {
            CupertinoIcon(
                iconCode = CupertinoIcons.sliderHorizontal3,
                size = 16.dp,
                tint = OnvoColor.primary,
                contentDescription = null,
            )
        }
    }
}

@Composable
private fun ComposeFloatingButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val composeLabel = tr("shell.compose")
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .size(ComposeFabSize)
            .pressScale(interactionSource)
            .onvoGlass(variant = GlassVariant.Tinted(OnvoColor.brand), shape = CircleShape)
            .semantics {
                contentDescription = composeLabel
                role = Role.Button
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        CupertinoIcon(
            iconCode = CupertinoIcons.squarePencil,
            size = 22.dp,
            tint = Color.White,
            contentDescription = null,
        )
    }
}
