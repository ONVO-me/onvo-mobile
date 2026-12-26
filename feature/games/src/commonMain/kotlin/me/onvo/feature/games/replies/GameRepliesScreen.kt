package me.onvo.feature.games.replies

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.ErrorState
import me.onvo.design.components.Hint
import me.onvo.design.components.LoadMoreFooter
import me.onvo.design.components.PullToRefresh
import me.onvo.design.components.SkeletonList
import me.onvo.design.components.SkeletonRow
import me.onvo.design.controls.BottomActionBar
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.controls.rememberTopBarState
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.navigation.LocalNavigator
import me.onvo.platform.system.Clipboard
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
internal fun GameRepliesRoot(
    game: String,
    comment: String?,
) {
    val model = koinViewModel<GameRepliesViewModel>(key = "replies/$game/$comment") { parametersOf(game, comment) }
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val clipboard = koinInject<Clipboard>()
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    LaunchedEffect(model) { model.effects.collect { it.tell(toasts, haptics) } }
    val copy = remember(clipboard) { { text: String -> clipboard.copy(text) } }
    GameRepliesScreen(state, model::onIntent, navigator::back, copy)
}

/** Everything people wrote about a game, newest first, and the place to write at the bottom. */
@Composable
internal fun GameRepliesScreen(
    state: GameRepliesState,
    onIntent: (GameRepliesIntent) -> Unit,
    onBack: () -> Unit,
    onCopy: (String) -> Unit,
    list: LazyListState = rememberLazyListState(),
) {
    val replies = state.replies
    val comments = replies.discussion.comments
    val focus = remember { FocusRequester() }
    val prompts = remember { ReplyPrompts() }
    val send = remember(onIntent) { { intent: RepliesIntent -> onIntent(GameRepliesIntent.Replies(intent)) } }
    val taps = rememberCommentTaps(prompts, onCopy, send) { focus.requestFocus() }
    OnvoPage(
        topBar = {
            OnvoTopBar(tr("games.replies.title"), onBack = onBack, subtitle = state.title, state = rememberTopBarState(list))
        },
        bottomBar = {
            BottomActionBar(isVisible = state.canWrite) {
                ReplyComposer(replies, send, focus, Modifier.widthIn(max = OnvoSize.readable), isFloating = true)
            }
        },
    ) { padding ->
        PullToRefresh(
            state.isRefreshing,
            { onIntent(GameRepliesIntent.Refresh) },
            Modifier.fillMaxSize(),
            topInset = padding.calculateTopPadding(),
        ) {
            Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
                LazyColumn(
                    Modifier.widthIn(max = OnvoSize.readable).fillMaxSize(),
                    list,
                    PaddingValues(
                        start = OnvoSpacing.page,
                        end = OnvoSpacing.page,
                        top = padding.calculateTopPadding() + OnvoSpacing.xs,
                        bottom = padding.calculateBottomPadding() + OnvoSpacing.lg,
                    ),
                ) {
                    if (!state.isOnline &&
                        comments.items.isNotEmpty()
                    ) {
                        item("offline") { Hint(tr("games.offline.action"), Modifier.padding(bottom = OnvoSpacing.sm), OnvoIcon.Offline) }
                    }
                    when {
                        comments.items.isNotEmpty() -> {
                            items(comments.items, key = { it.id }) { comment ->
                                CommentThread(comment, replies, taps, Modifier.animateItem().padding(bottom = 6.dp), state.highlighted)
                            }
                            item("footer") { LoadMoreFooter(comments.hasMore, comments.error, { send(RepliesIntent.More) }) }
                        }
                        state.error != null ->
                            item("error") {
                                ErrorState(state.error, Modifier.fillParentMaxSize(CENTERED), { onIntent(GameRepliesIntent.Refresh) })
                            }
                        comments.isLoaded ->
                            item("empty") {
                                EmptyState(
                                    tr("games.replies.empty"),
                                    Modifier.fillParentMaxSize(CENTERED),
                                    EmptyArt.Reviews,
                                    message = tr("games.replies.write"),
                                )
                            }
                        else -> item("loading") { SkeletonList(6) { SkeletonRow(avatar = 36.dp, margin = 0.dp) } }
                    }
                }
            }
        }
    }
    ReplyPromptsHost(prompts, state.game, send)
    LoadMoreNearEnd(list) { if (comments.hasMore && !comments.isLoadingMore && comments.error == null) send(RepliesIntent.More) }
    LaunchedEffect(state.target) {
        val target = state.target ?: return@LaunchedEffect
        val index = comments.items.indexOfFirst { it.id == replies.discussion.topComment(target)?.id }
        if (index >= 0) list.animateScrollToItem(index)
        onIntent(GameRepliesIntent.Arrived)
    }
}

@Composable
private fun LoadMoreNearEnd(
    list: LazyListState,
    onLoad: () -> Unit,
) {
    val load by rememberUpdatedState(onLoad)
    LaunchedEffect(list) {
        snapshotFlow {
            val last =
                list.layoutInfo.visibleItemsInfo
                    .lastOrNull()
                    ?.index ?: 0
            val total = list.layoutInfo.totalItemsCount
            total to (last >= total - DISTANCE)
        }.collect { (_, isNear) -> if (isNear) load() }
    }
}

private const val DISTANCE = 5
private const val CENTERED = 0.8f
