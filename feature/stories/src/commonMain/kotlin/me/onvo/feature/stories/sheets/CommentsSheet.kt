package me.onvo.feature.stories.sheets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import me.onvo.core.state.LoadState
import me.onvo.design.components.EmptyState
import me.onvo.design.components.ErrorState
import me.onvo.design.components.SkeletonList
import me.onvo.design.components.SkeletonRow
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.SheetHeader
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.domain.stories.Story
import me.onvo.domain.stories.StoryComment

/** What leads out of the comments. */
internal class CommentsExits(
    val onPerson: (Author) -> Unit = {},
    val onReport: (Author) -> Unit = {},
    val onLink: (String) -> Unit = {},
    val onCopy: (String) -> Unit = {},
    /** Runs the action for a member, and asks a guest to sign in first. */
    val asMember: (() -> Unit) -> Unit = { it() },
)

/** The comments below a story, with one level of answers, and the field to add one. */
@Composable
internal fun ColumnScope.CommentsSheet(
    story: Story,
    state: CommentsState,
    onIntent: (CommentsIntent) -> Unit,
    exits: CommentsExits,
    focus: FocusRequester = remember { FocusRequester() },
) {
    SheetHeader(
        tr("stories.comments"),
        subtitle = if (state.count > 0) trPlural("stories.commentsCount", state.count) else null,
    )
    var deleting by remember { mutableStateOf<StoryComment?>(null) }
    val haptics = rememberHaptics()
    val rows =
        CommentRows(
            story,
            state,
            onIntent,
            exits,
            answer = { comment ->
                exits.asMember {
                    onIntent(CommentsIntent.Answer(comment))
                    focus.requestFocus()
                }
            },
            requestDelete = { deleting = it },
        )
    Box(Modifier.weight(1f).fillMaxWidth()) {
        when (val comments = state.comments) {
            LoadState.Idle, LoadState.Loading -> SkeletonList(4, Modifier.padding(top = OnvoSpacing.sm)) { SkeletonRow(avatar = 36.dp) }
            // Never the words for an empty list: there may be many.
            is LoadState.Failed ->
                ErrorState(
                    comments.problem,
                    message = tr(if (state.isClosed) "stories.comments.ended" else "stories.comments.loadError"),
                    onRetry = if (state.isClosed) null else ({ onIntent(CommentsIntent.Load) }),
                )
            is LoadState.Loaded ->
                if (state.rows.isEmpty() && state.pending.isEmpty()) {
                    EmptyState(tr("stories.noComments"), Modifier.align(Alignment.Center), icon = OnvoIcon.Comment)
                } else {
                    Comments(rows)
                }
        }
    }
    CommentBar(state, onIntent, focus, onSignIn = { exits.asMember {} })
    deleting?.let { comment ->
        ConfirmDialog(
            title = tr("feed.delete.reply.title"),
            message = tr("feed.delete.reply.text"),
            confirmTitle = tr("confirm.delete"),
            onConfirm = {
                haptics.tap()
                onIntent(CommentsIntent.Delete(comment))
            },
            onDismiss = { deleting = null },
            isDestructive = true,
        )
    }
}

@Composable
private fun Comments(rows: CommentRows) {
    val list = rememberLazyListState()
    val newest = rows.state.pending.lastOrNull()
    var shown by remember { mutableLongStateOf(0) }
    LaunchedEffect(newest?.id) {
        if (newest == null || newest.id <= shown) return@LaunchedEffect
        shown = newest.id
        val place =
            list.layoutInfo.visibleItemsInfo
                .lastOrNull()
                ?.index ?: 0
        val index = rows.placeOf(newest)
        if (index !in list.firstVisibleItemIndex..<place) list.animateScrollToItem(index)
    }
    LazyColumn(
        Modifier.fillMaxWidth(),
        list,
        contentPadding = PaddingValues(start = OnvoSpacing.page, end = OnvoSpacing.page, bottom = OnvoSpacing.xl),
    ) { with(rows) { show() } }
}

/** Puts the threads into one flat list, so that a long one costs no more than what is seen of it. */
private class CommentRows(
    val story: Story,
    val state: CommentsState,
    val onIntent: (CommentsIntent) -> Unit,
    val exits: CommentsExits,
    val answer: (StoryComment) -> Unit,
    val requestDelete: (StoryComment) -> Unit,
) {
    fun LazyListScope.show() {
        for (comment in state.rows) {
            item(comment.id, "comment") { Row(comment, Modifier.animateItem()) }
            // Server keeps one nesting level; replying to an answer routes below the same parent.
            items(comment.replies, { it.id }, { "answer" }) { Row(it, Modifier.animateItem().answer()) }
            items(state.pending(comment.id), { "pending-${it.id}" }, { "pending" }) { Pending(it, Modifier.animateItem().answer()) }
        }
        items(state.pending(null), { "pending-${it.id}" }, { "pending" }) { Pending(it, Modifier.animateItem()) }
        // Words for a comment that is not in the list any more must not disappear without a trace.
        val known = state.rows.map { it.id }
        items(state.pending.filter { it.parentId != null && it.parentId !in known }, { "pending-${it.id}" }, { "pending" }) {
            Pending(it, Modifier.animateItem())
        }
    }

    fun placeOf(comment: PendingComment): Int {
        var place = 0
        for (row in state.rows) {
            place += 1 + row.replies.size + state.pending(row.id).size
            if (row.id == comment.parentId) return place - 1
        }
        return place + state.pending(null).size - 1
    }

    @Composable
    private fun Row(
        comment: StoryComment,
        modifier: Modifier,
    ) = CommentRow(
        comment = comment,
        isStoryOwner = comment.author.id == story.user.id && !comment.isAnonymous,
        canReport = comment.author.id != state.me?.id,
        onAnswer = if (!state.isClosed) ({ answer(comment) }) else null,
        onLike = { exits.asMember { onIntent(CommentsIntent.ToggleLike(comment)) } },
        exits = exits,
        modifier = modifier,
        onDelete = if (comment.canDelete) ({ requestDelete(comment) }) else null,
    )

    @Composable
    private fun Pending(
        comment: PendingComment,
        modifier: Modifier,
    ) = PendingCommentRow(
        comment,
        state.me,
        canRetry = !state.isClosed,
        onRetry = { onIntent(CommentsIntent.Retry(comment.id)) },
        onDiscard = { onIntent(CommentsIntent.Discard(comment.id)) },
        modifier = modifier,
    )
}

/** Moves an answer in and draws the line that ties it to its comment. */
@Composable
private fun Modifier.answer(): Modifier {
    val color = OnvoTheme.colors.hairline
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return drawBehind {
        val width = 2.dp.toPx()
        val x = 17.dp.toPx()
        drawRoundRect(color, Offset(if (isRtl) size.width - x - width else x, 0f), Size(width, size.height), CornerRadius(width))
    }.padding(start = 40.dp)
}
