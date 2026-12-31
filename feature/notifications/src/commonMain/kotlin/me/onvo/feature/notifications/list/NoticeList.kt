package me.onvo.feature.notifications.list

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.error.AppError
import me.onvo.core.error.FailureKind
import me.onvo.core.paging.PagedPhase
import me.onvo.design.components.ChipBar
import me.onvo.design.components.Choice
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.ErrorState
import me.onvo.design.components.InlineErrorState
import me.onvo.design.components.LoadMoreFooter
import me.onvo.design.components.LocalIsOnline
import me.onvo.design.components.OfflineBanner
import me.onvo.design.components.SectionHeader
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.SkeletonList
import me.onvo.design.components.SkeletonRow
import me.onvo.design.components.skeleton
import me.onvo.design.components.failureOf
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.notifications.NotificationFilter
import me.onvo.domain.people.Author
import me.onvo.feature.notifications.RowCard
import me.onvo.feature.notifications.requests.RequestRowView
import me.onvo.feature.notifications.requests.RequestSummary

/** Ways out of the list that are not about one row. */
internal class NoticeExits(
    val openProfile: (Author) -> Unit = {},
    val openRequests: () -> Unit = {},
    val findPeople: () -> Unit = {},
)

/** The page of one chip. */
@Composable
internal fun NoticeList(
    state: NotificationsState,
    list: LazyListState,
    padding: PaddingValues,
    margin: Dp,
    guestAvatar: String?,
    exits: NoticeExits,
    onIntent: (NotificationsIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isAtTop by remember(list) { derivedStateOf { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset < 200 } }
    LaunchedEffect(isAtTop, state.filter) { onIntent(NotificationsIntent.AtTop(isAtTop)) }
    val page = state.page
    val side = Modifier.padding(horizontal = margin)
    LazyColumn(modifier.fillMaxSize(), list, padding) {
        head(state, side, margin, exits, onIntent)
        val error = page.list.error
        when {
            page.list.isFirstLoad -> item("loading", "loading") { Loading(side) }
            error != null -> item("failed", "state") { Failed(error) { onIntent(NotificationsIntent.Retry) } }
            page.sections.isEmpty() && (page.looksFurther || page.list.moreError != null) -> Unit
            page.sections.isEmpty() -> item("empty", "state") { Empty(state.filter, exits, onIntent) }
            else -> rows(state, side, guestAvatar, onIntent)
        }
        if (page.list.phase == PagedPhase.Loaded && page.list.items.isNotEmpty()) {
            item("end", "end") { LoadMoreFooter(page.list, { onIntent(NotificationsIntent.LoadMore) }, side.padding(top = OnvoSpacing.sm)) }
        }
    }
}

private fun LazyListScope.head(
    state: NotificationsState,
    side: Modifier,
    margin: Dp,
    exits: NoticeExits,
    onIntent: (NotificationsIntent) -> Unit,
) {
    if (state.push != PushPrompt.None) {
        item("push", "push") { PushCard(state.push, onIntent, side.padding(top = OnvoSpacing.sm, bottom = OnvoSpacing.xs).moves(this)) }
    }
    val requests = state.requests
    val open = requests.rows.count { !it.isApproved }
    if (requests.rows.isNotEmpty() && open <= MAX_INLINE && requests.total <= MAX_INLINE) {
        itemsIndexed(requests.rows, { _, row -> "request:${row.person.id}" }, { _, _ -> "request" }) { index, row ->
            val isFirst = index == 0
            val isLast = index == requests.rows.lastIndex
            val space = Modifier.padding(top = if (isFirst) OnvoSpacing.sm else 0.dp, bottom = if (isLast) OnvoSpacing.xs else 0.dp)
            RowCard(isFirst, isLast, side.then(space).moves(this)) {
                RequestRowView(
                    row,
                    exits.openProfile,
                    onApprove = { onIntent(NotificationsIntent.Approve(it)) },
                    onDecline = { onIntent(NotificationsIntent.Decline(it)) },
                )
            }
        }
    } else if (open > 0) {
        item("requests", "requests") {
            RowCard(true, true, side.padding(top = OnvoSpacing.sm, bottom = OnvoSpacing.xs).moves(this)) {
                RequestSummary(requests, exits.openRequests)
            }
        }
    }
    item("chips", "chips") {
        ChipBar(
            selection = state.filter,
            choices = NotificationFilter.chips.map { Choice(it, tr(it.titleKey)) }.toImmutableList(),
            onSelect = { onIntent(NotificationsIntent.Choose(it)) },
            modifier = Modifier.padding(vertical = OnvoSpacing.sm),
            label = tr("notif.title"),
            margin = margin,
        )
    }
    if (state.page.list.items
            .isNotEmpty()
    ) {
        val error = state.page.list.refreshError
        item("news", "news") {
            // Without a network the reason is known, and the rows are the saved ones.
            if (!LocalIsOnline.current) {
                OfflineBanner(side, tr("profile.offline.saved"))
            } else if (error != null) {
                InlineErrorState(error, { onIntent(NotificationsIntent.Refresh) }, side)
            }
        }
    }
}

private fun LazyListScope.rows(
    state: NotificationsState,
    side: Modifier,
    guestAvatar: String?,
    onIntent: (NotificationsIntent) -> Unit,
) {
    for (section in state.page.sections) {
        item("age:${section.age}", "age") {
            SectionHeader(tr(section.age.titleKey), side.padding(top = OnvoSpacing.md, bottom = OnvoSpacing.sm).moves(this))
        }
        itemsIndexed(section.rows, { _, notice -> notice.id }, { _, _ -> "notice" }) { index, notice ->
            LaunchedEffect(notice.id) { onIntent(NotificationsIntent.Seen(notice)) }
            RowCard(index == 0, index == section.rows.lastIndex, side.moves(this)) {
                NoticeCell(notice, notice.onlyPerson?.let { state.follows[it.id] }, guestAvatar, onIntent)
            }
        }
    }
}

private fun Modifier.moves(scope: LazyItemScope): Modifier =
    with(scope) { animateItem(OnvoMotion.fade(), OnvoMotion.layout(), OnvoMotion.fade()) }

@Composable
private fun Loading(side: Modifier) {
    Column(side.padding(top = OnvoSpacing.md)) {
        SkeletonLine(width = 76.dp, height = 14.dp, modifier = Modifier.padding(bottom = OnvoSpacing.sm).skeleton())
        RowCard(isFirst = true, isLast = true) {
            SkeletonList(
                6,
                Modifier.padding(vertical = OnvoSpacing.lg),
                spacing = OnvoSpacing.xl,
            ) { SkeletonRow(avatar = FaceSize, margin = 14.dp) }
        }
    }
}

@Composable
private fun Failed(
    error: AppError,
    onRetry: () -> Unit,
) {
    val isOffline = failureOf(error) == FailureKind.Offline
    ErrorState(
        error,
        Modifier.fillMaxWidth().padding(top = OnvoSpacing.xl),
        onRetry,
        message = tr(if (isOffline) "alerts.offline.text" else "alerts.error"),
    )
}

@Composable
private fun Empty(
    filter: NotificationFilter,
    exits: NoticeExits,
    onIntent: (NotificationsIntent) -> Unit,
) {
    Box(Modifier.fillMaxWidth().heightIn(min = 320.dp), Alignment.Center) {
        if (filter == NotificationFilter.All) {
            EmptyState(tr("alerts.empty.title"), art = EmptyArt.Notifications, message = tr("alerts.empty.text")) {
                OnvoButton(tr("people.find"), exits.findPeople, icon = OnvoIcon.Search)
            }
        } else {
            EmptyState(tr("alerts.filtered.title"), art = EmptyArt.Notifications) {
                OnvoButton(
                    tr("alerts.filtered.action"),
                    { onIntent(NotificationsIntent.Choose(NotificationFilter.All)) },
                    kind = ButtonKind.Secondary,
                )
            }
        }
    }
}

/** More requests than this are one line. */
private const val MAX_INLINE = 2
