package me.onvo.ui.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator
import kotlinx.coroutines.flow.MutableStateFlow
import me.onvo.domain.events.AppEvent
import me.onvo.domain.events.AppEvents
import me.onvo.domain.repository.AppStatus
import me.onvo.domain.repository.StatusRepository
import me.onvo.presentation.feature.home.ThreadListContract
import me.onvo.presentation.feature.home.ThreadListSource
import me.onvo.presentation.feature.home.ThreadListViewModel
import me.onvo.ui.common.EmptyArt
import me.onvo.ui.common.EmptyStateView
import me.onvo.ui.common.ErrorStateView
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.Refreshable
import me.onvo.ui.common.SkeletonThreadCard
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.asString
import me.onvo.ui.common.resolve
import me.onvo.ui.common.tr
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.viewmodel.koinViewModel

/**
 * Shared scrollable feed of [ThreadCard]s backing Bookmarks and Category feeds
 * (ports iOS `ThreadFeedView`). Handles loading skeletons, pull-to-refresh,
 * retryable pagination errors, and live [AppEvents] reply-count sync.
 */
@Composable
fun ThreadFeed(
    source: ThreadListSource,
    onOpenThread: (postId: String, messageId: String?) -> Unit,
    onOpenProfile: (usernameOrId: String) -> Unit,
    emptyTitle: String,
    emptyArt: EmptyArt = EmptyArt.Bookmarks,
    modifier: Modifier = Modifier,
    viewModel: ThreadListViewModel = koinViewModel(),
    statusRepository: StatusRepository? = koinOrNull(),
    appEvents: AppEvents? = koinOrNull(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val statusFlow = remember(statusRepository) { statusRepository?.status ?: MutableStateFlow<AppStatus?>(null) }
    val status by statusFlow.collectAsStateWithLifecycle()
    val currentUserId = status?.user?.id
    val actionsState = rememberPostActionsState()

    LaunchedEffect(source) {
        viewModel.onIntent(ThreadListContract.Intent.Load(source))
    }

    LaunchedEffect(appEvents) {
        appEvents?.events?.collect { event ->
            if (event is AppEvent.ReplyAdded) {
                viewModel.onIntent(ThreadListContract.Intent.ReplyAdded(event.postId))
            }
        }
    }

    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            is ThreadListContract.Effect.ShowError -> ToastCenter.error(effect.message.resolve())
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(OnvoColor.systemGroupedBackground),
    ) {
        when {
            state.posts.isNotEmpty() -> {
                Refreshable(
                    isRefreshing = state.isRefreshing,
                    onRefresh = { viewModel.onIntent(ThreadListContract.Intent.Refresh) },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            horizontal = OnvoSpacing.md,
                            vertical = OnvoSpacing.sm,
                        ),
                        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                    ) {
                        itemsIndexed(
                            items = state.posts,
                            key = { _, post -> post.id },
                        ) { index, post ->
                            LaunchedEffect(post.id, state.posts.size) {
                                if (index >= state.posts.lastIndex - 3) {
                                    viewModel.onIntent(ThreadListContract.Intent.LoadMore)
                                }
                            }
                            ThreadCard(
                                post = post,
                                isOwn = currentUserId != null && post.authorId == currentUserId,
                                onOpenThread = onOpenThread,
                                onOpenProfile = onOpenProfile,
                                onLike = { viewModel.onIntent(ThreadListContract.Intent.LikeToggled(post.id)) },
                                onBookmark = { viewModel.onIntent(ThreadListContract.Intent.BookmarkToggled(post.id)) },
                                onRepost = { viewModel.onIntent(ThreadListContract.Intent.RepostToggled(post.id)) },
                                onDeleted = { viewModel.onIntent(ThreadListContract.Intent.PostDeleted(post.id)) },
                                onUpdated = { viewModel.onIntent(ThreadListContract.Intent.PostUpdated(it)) },
                                onMutedAuthor = { viewModel.onIntent(ThreadListContract.Intent.AuthorMuted(it)) },
                                actionsState = actionsState,
                            )
                        }

                        item(key = "thread_feed_footer") {
                            FeedPaginationFooter(
                                isLoadingMore = state.isLoadingMore,
                                loadMoreError = state.loadMoreError?.asString(),
                                showCaughtUp = !state.hasMore,
                                onRetry = { viewModel.onIntent(ThreadListContract.Intent.RetryLoadMore) },
                            )
                        }
                    }
                }
            }
            state.error != null -> {
                ErrorStateView(
                    retry = { viewModel.onIntent(ThreadListContract.Intent.Refresh) },
                    message = state.error?.asString(),
                )
            }
            state.hasLoadedOnce -> {
                EmptyStateView(
                    art = emptyArt,
                    title = emptyTitle,
                )
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        horizontal = OnvoSpacing.md,
                        vertical = OnvoSpacing.sm,
                    ),
                    verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                ) {
                    items(4) {
                        SkeletonThreadCard()
                    }
                }
            }
        }
    }

    PostActionsHost(
        state = actionsState,
        callbacks = PostActionCallbacks(
            onOpenProfile = onOpenProfile,
            onDeleted = { viewModel.onIntent(ThreadListContract.Intent.PostDeleted(it)) },
            onUpdated = { viewModel.onIntent(ThreadListContract.Intent.PostUpdated(it)) },
            onMutedAuthor = { viewModel.onIntent(ThreadListContract.Intent.AuthorMuted(it)) },
        ),
    )
}

@Composable
internal fun FeedPaginationFooter(
    isLoadingMore: Boolean,
    loadMoreError: String?,
    showCaughtUp: Boolean,
    onRetry: () -> Unit,
) {
    when {
        isLoadingMore -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = OnvoSpacing.lg),
                contentAlignment = Alignment.Center,
            ) {
                AdaptiveCircularProgressIndicator()
            }
        }
        loadMoreError != null -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = OnvoSpacing.md),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xs),
            ) {
                Text(
                    text = loadMoreError,
                    style = OnvoFont.footnote,
                    color = OnvoColor.secondaryLabel,
                )
                TextButton(onClick = onRetry) {
                    Text(
                        text = tr("timeline.retry"),
                        style = OnvoFont.subheadline,
                        color = OnvoColor.brand,
                    )
                }
            }
        }
        showCaughtUp -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = OnvoSpacing.lg),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = tr("timeline.caughtUp"),
                    style = OnvoFont.footnote,
                    color = OnvoColor.secondaryLabel,
                )
            }
        }
    }
}
