package me.onvo.feature.inbox.list

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.InfoNote
import me.onvo.design.components.LocalIsOnline
import me.onvo.design.components.NoteTone
import me.onvo.design.components.SkeletonRow
import me.onvo.design.components.SwipeActions
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.Spinner
import me.onvo.design.controls.contextMenu
import me.onvo.design.controls.pressable
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.navigation.Route

/** The rows of a place, with what stands there while there are none and what comes after the last. */
internal fun LazyListScope.inboxRows(
    list: InboxListState,
    context: InboxMenuContext,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onIntent: (InboxRowIntent) -> Unit,
    /** Reading a whole history for each letter is too much, so older rows load on request. */
    isSearching: Boolean = false,
    /** The page beside the list, where there is room for two. */
    chosen: Route? = null,
    empty: @Composable LazyItemScope.() -> Unit,
) {
    when (list.phase) {
        InboxListState.Phase.Loading ->
            items(8, key = { "waiting-$it" }, contentType = { "waiting" }) { index ->
                WaitingRow()
                // Older rows can still fit this place, so it reads on by itself.
                if (index == 0 && list.hasMore) LaunchedEffect(list.end) { onLoadMore() }
            }
        InboxListState.Phase.Failed -> item("failure") { InboxFailure(list.isOffline, onRetry) }
        InboxListState.Phase.Empty -> item("empty") { empty() }
        InboxListState.Phase.Ready -> {
            items(list.rows, key = { it.entry.id }, contentType = { "row" }) { row ->
                SwipeableRow(row, context, row.entry.isOn(chosen), onIntent, Modifier.animateItem())
            }
            if (list.hasProblem) {
                item("problem") { PartialProblem(list.isOffline, onRetry) }
            } else if (list.hasMore && isSearching) {
                item("older") { SearchOlder(list.isLoadingMore, onLoadMore) }
            } else if (list.hasMore) {
                item("more") { LoadingMore(list.end, onLoadMore) }
            }
        }
    }
}

@Composable
private fun SwipeableRow(
    row: InboxRowState,
    context: InboxMenuContext,
    isChosen: Boolean,
    onIntent: (InboxRowIntent) -> Unit,
    modifier: Modifier,
) {
    val menu = rowMenu(row, context, onIntent)
    SwipeActions(modifier.column(), startActions(row, onIntent), endActions(row, context, onIntent), allowsFullSwipe = true) {
        InboxRow(
            row,
            Modifier
                .background(if (isChosen) OnvoTheme.colors.fill else Color.Transparent, OnvoShape.xl)
                .semantics { if (isChosen) selected = true }
                .contextMenu(menu)
                .pressable(onClick = { onIntent(InboxRowIntent.Open(row)) }, scale = 0.985f, shape = OnvoShape.xl),
        )
    }
}

@Composable
private fun WaitingRow() {
    SkeletonRow(Modifier.column().skeleton().padding(vertical = 11.dp), avatar = InboxPictureSize)
}

@Composable
private fun LoadingMore(
    end: Any,
    onLoadMore: () -> Unit,
) {
    LaunchedEffect(end) { onLoadMore() }
    Box(Modifier.fillMaxWidth().heightIn(min = 64.dp), contentAlignment = Alignment.Center) { Spinner() }
}

@Composable
private fun SearchOlder(
    isLoading: Boolean,
    onLoadMore: () -> Unit,
) {
    Box(Modifier.fillMaxWidth().padding(vertical = OnvoSpacing.md), contentAlignment = Alignment.Center) {
        OnvoButton(
            tr("inbox.list.searchOlder"),
            onLoadMore,
            icon = OnvoIcon.Clock,
            kind = ButtonKind.Secondary,
            size = ButtonSize.Small,
            isLoading = isLoading,
        )
    }
}

@Composable
private fun PartialProblem(
    isOffline: Boolean,
    onRetry: () -> Unit,
) {
    // Without a network the note at the top says it already, and trying again can not help.
    if (!LocalIsOnline.current) return
    InfoNote(
        text = tr(if (isOffline) "inbox.list.offline" else "inbox.list.partialError"),
        modifier = Modifier.column().padding(OnvoSpacing.page),
        icon = if (isOffline) OnvoIcon.Offline else OnvoIcon.Warning,
        tone = if (isOffline) NoteTone.Neutral else NoteTone.Warning,
        actionTitle = tr("dm.retry"),
        onAction = onRetry,
    )
}

/** Nothing could be read, and nothing is saved on the device. */
@Composable
internal fun InboxFailure(
    isOffline: Boolean,
    onRetry: () -> Unit,
) {
    EmptyState(
        art = if (isOffline) EmptyArt.Offline else EmptyArt.Broken,
        title = tr("inbox.list.error"),
        message = if (isOffline) tr("inbox.list.offlineEmpty") else null,
        modifier = Modifier.padding(top = OnvoSpacing.xxl),
    ) {
        OnvoButton(tr("dm.retry"), onRetry, icon = OnvoIcon.Refresh, kind = ButtonKind.Secondary)
    }
}
