package me.onvo.feature.thread

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.ErrorState
import me.onvo.design.components.OfflineBanner
import me.onvo.design.components.PullToRefresh
import me.onvo.design.components.SkeletonCircle
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.controls.Spinner
import me.onvo.design.controls.rememberTopBarState
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.posts.PostThread
import me.onvo.domain.posts.ReplyTree
import me.onvo.shared.people.mention.MentionState
import me.onvo.shared.posts.card.PostPage
import me.onvo.shared.posts.list.PostSkeleton
import me.onvo.shared.posts.list.readable

/** A post with its replies, and the field to answer. */
@Composable
internal fun ThreadScreen(
    state: ThreadState,
    onIntent: (ThreadIntent) -> Unit,
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    is24Hour: Boolean,
    listState: LazyListState = rememberLazyListState(),
    /** The reply that a link led to, tinted for a moment. */
    tinted: String? = null,
    mentions: MentionState? = null,
    focus: FocusRequester = remember { FocusRequester() },
    onShowNew: () -> Unit = {},
) {
    OnvoPage(
        topBar = {
            OnvoTopBar(tr("thread.title"), onBack = onBack, state = rememberTopBarState(listState), actions = {
                if (state.replyCount > 1) SortButton(state.sort) { onIntent(ThreadIntent.Sort(it)) }
            })
        },
        bottomBar = { if (state.phase != ThreadPhase.Unavailable) Bottom(state, mentions, focus, onIntent, onSignIn, onShowNew) },
    ) { padding ->
        PullToRefresh(state.isRefreshing, { onIntent(ThreadIntent.Refresh) }, topInset = padding.calculateTopPadding()) {
            LazyColumn(Modifier.fillMaxSize(), listState, padding) {
                if (state.thread != null) item(key = "offline") { OfflineBanner(text = tr("feed.thread.offline")) }
                val thread = state.thread
                if (thread == null) {
                    item(key = "placeholder") { Placeholder(state.phase) { onIntent(ThreadIntent.Refresh) } }
                } else {
                    item(key = "post", contentType = "post") {
                        PostPage(thread.post, is24Hour, Modifier.readable()) { onIntent(ThreadIntent.Answer(null)) }
                    }
                    replies(state, thread, tinted, onIntent)
                }
            }
        }
    }
}

private fun LazyListScope.replies(
    state: ThreadState,
    thread: PostThread,
    tinted: String?,
    onIntent: (ThreadIntent) -> Unit,
) {
    if (!state.hasReplies) {
        item(key = "end") {
            if (state.moreFailed) MoreFailed { onIntent(ThreadIntent.LoadMore) } else ReplySkeletons()
        }
        return
    }
    item(key = "heading") { Heading(state) }
    if (state.rows.isEmpty() && !state.hasMore) {
        item(key = "empty") { EmptyState(tr("thread.noReplies"), Modifier.animateItem(), icon = OnvoIcon.Comment) }
    }
    items(state.rows, key = { it.id }, contentType = { if (it.row is ReplyTree.Row.Reply) "reply" else "pending" }) { line ->
        val modifier = Modifier.animateItem(fadeInSpec = OnvoTheme.motion.fade()).readable()
        when (val row = line.row) {
            is ReplyTree.Row.Reply ->
                ReplyRow(
                    reply = row.post,
                    line = line,
                    threadOwner = thread.post.writer,
                    isTinted = tinted == row.id,
                    onReply = { onIntent(ThreadIntent.Answer(row.post)) },
                    onTurn = { onIntent(ThreadIntent.Turn(row.id)) },
                    modifier = modifier,
                )
            is ReplyTree.Row.Pending ->
                PendingReplyRow(
                    reply = row.reply,
                    line = line,
                    onRetry = { onIntent(ThreadIntent.Retry(row.id)) },
                    onTakeBack = { onIntent(ThreadIntent.TakeBack(row.id)) },
                    modifier = modifier,
                )
        }
    }
    item(key = "end") { End(state, onIntent) }
}

@Composable
private fun Heading(state: ThreadState) {
    val count = state.replyCount
    if (count == 0) return
    val title =
        when {
            state.hasMore -> tr("thread.repliesHeading") + " · " + OnvoFormat.leftToRight("$count+")
            else -> trPlural("feed.thread.replies", count)
        }
    Text(
        title,
        Modifier
            .readable()
            .padding(horizontal = OnvoSpacing.page)
            .padding(top = OnvoSpacing.xl, bottom = OnvoSpacing.xs)
            .semantics { heading() },
        style = OnvoTheme.type.headline,
        color = OnvoTheme.colors.text,
    )
}

@Composable
private fun End(
    state: ThreadState,
    onIntent: (ThreadIntent) -> Unit,
) {
    when {
        state.hidden > 0 ->
            OnvoButton(
                tr("feed.thread.showMore", "count" to state.hidden),
                { onIntent(ThreadIntent.ShowMore) },
                Modifier.readable().padding(OnvoSpacing.page),
                icon = OnvoIcon.ChevronDown,
                kind = ButtonKind.Secondary,
                fullWidth = true,
            )
        state.moreFailed -> MoreFailed { onIntent(ThreadIntent.LoadMore) }
        state.hasMore -> {
            // Asked again for every page, so that each of them brings the next one while the end is on screen.
            LaunchedEffect(state.replyCount, state.isLoadingMore) { if (!state.isLoadingMore) onIntent(ThreadIntent.LoadMore) }
            val loading = tr("common.loading")
            Box(Modifier.fillMaxWidth().heightIn(min = 64.dp), contentAlignment = Alignment.Center) {
                Spinner(Modifier.semantics { contentDescription = loading }, color = OnvoTheme.colors.textTertiary)
            }
        }
    }
}

@Composable
private fun MoreFailed(onRetry: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = OnvoSpacing.page),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(tr("timeline.loadError"), Modifier.weight(1f, fill = false), OnvoTheme.colors.textSecondary, style = OnvoTheme.type.meta)
        OnvoButton(tr("timeline.retry"), onRetry, kind = ButtonKind.Secondary, size = ButtonSize.Small)
    }
}

@Composable
private fun Placeholder(
    phase: ThreadPhase,
    onRetry: () -> Unit,
) {
    when (phase) {
        ThreadPhase.Loading, ThreadPhase.Loaded -> {
            Column(Modifier.skeleton()) {
                PostSkeleton(showsMedia = true)
                ReplySkeletonRows()
            }
        }
        ThreadPhase.Unavailable -> EmptyState(tr("notif.unavailable"), Modifier.padding(top = 80.dp), art = EmptyArt.Timeline)
        is ThreadPhase.Failed -> ErrorState(phase.error, Modifier.padding(top = 80.dp), onRetry)
    }
}

@Composable
private fun ReplySkeletons() {
    Column(Modifier.skeleton()) { ReplySkeletonRows() }
}

@Composable
private fun ReplySkeletonRows() {
    Column(Modifier.readable().padding(OnvoSpacing.page), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl)) {
        repeat(4) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SkeletonCircle(size = 34.dp)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SkeletonLine(width = 120.dp)
                    SkeletonLine()
                    SkeletonLine(Modifier.fillMaxWidth(0.6f))
                }
            }
        }
    }
}

@Composable
private fun SortButton(
    sort: ReplySort,
    onSort: (ReplySort) -> Unit,
) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(OnvoIcon.Sort, tr("posts.sort.label"), { isOpen = true })
        if (isOpen) {
            val items =
                ReplySort.entries.map { choice ->
                    MenuEntry(tr(choice.key), isChecked = choice == sort) { onSort(choice) }
                }
            OnvoMenu(isOpen = true, onDismiss = { isOpen = false }, items = items.toImmutableList())
        }
    }
}

@Composable
private fun Bottom(
    state: ThreadState,
    mentions: MentionState?,
    focus: FocusRequester,
    onIntent: (ThreadIntent) -> Unit,
    onSignIn: () -> Unit,
    onShowNew: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            // Above the keyboard or the system bar, whichever reaches higher.
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(horizontal = OnvoSpacing.md, vertical = OnvoSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AnimatedVisibility(state.firstNew != null, enter = OnvoTheme.motion.appear, exit = OnvoTheme.motion.disappear) {
            OnvoButton(
                tr("feed.thread.newReplies"),
                onShowNew,
                icon = OnvoIcon.ArrowDown,
                kind = ButtonKind.GlassAction,
                size = ButtonSize.Small,
            )
        }
        if (state.me != null) {
            ReplyBar(state.writing, state.me, state.canSend, mentions, focus, onIntent)
        } else {
            GuestReplyBar(onSignIn)
        }
    }
}
