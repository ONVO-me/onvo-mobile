package me.onvo.feature.inbox.list

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.ChipBar
import me.onvo.design.components.Choice
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.OfflineBanner
import me.onvo.design.components.PullToRefresh
import me.onvo.design.components.SearchField
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.controls.rememberTopBarState
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.InboxFilter
import me.onvo.navigation.Route
import me.onvo.shared.people.PersonRow

/** What the bar of the inbox opens. */
data class InboxBarDoors(
    val onNotifications: () -> Unit = {},
    val onArchive: () -> Unit = {},
    val onSent: () -> Unit = {},
    val onSettings: () -> Unit = {},
)

@Composable
internal fun InboxScreen(
    state: InboxState,
    onIntent: (InboxIntent) -> Unit,
    doors: InboxDoors,
    bar: InboxBarDoors,
    list: LazyListState = rememberLazyListState(),
    chosen: Route? = null,
) {
    val act = { intent: InboxRowIntent -> onIntent(InboxIntent.Row(intent)) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val report by rememberUpdatedState(onIntent)
    LaunchedEffect(list) {
        // The first row may move a little before news has to wait.
        snapshotFlow { list.firstVisibleItemIndex < 2 }.distinctUntilChanged().collect { report(InboxIntent.AtTop(it)) }
    }
    LaunchedEffect(list) {
        snapshotFlow { list.isScrollInProgress }.filter { it }.collect { focus.clearFocus() }
    }
    OnvoPage(topBar = { InboxBar(state, doors, bar, list) }) { padding ->
        PullToRefresh(state.list.isRefreshing, { onIntent(InboxIntent.Refresh) }, topInset = padding.calculateTopPadding()) {
            LazyColumn(
                Modifier.fillMaxSize(),
                state = list,
                contentPadding = padding,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item("search") {
                    SearchField(
                        text = state.query,
                        onTextChange = { onIntent(InboxIntent.Search(it)) },
                        prompt = tr("inbox.list.search"),
                        modifier = Modifier.column().padding(horizontal = OnvoSpacing.page).padding(bottom = OnvoSpacing.xs),
                    )
                }
                item("chips") {
                    ChipBar(
                        selection = state.filter,
                        choices = InboxFilter.entries.map { Choice(it, it.title()) }.toImmutableList(),
                        onSelect = { onIntent(InboxIntent.Choose(it)) },
                        modifier = Modifier.column().padding(vertical = OnvoSpacing.xs),
                        label = tr("inbox.title"),
                    )
                }
                item("offline") { OfflineBanner(Modifier.column(), tr("inbox.list.offline")) }
                content(state, onIntent, act, doors, chosen)
            }
            NewsPill(state.hasNews, Modifier.align(Alignment.TopCenter).padding(padding).padding(top = OnvoSpacing.sm)) {
                scope.launch {
                    onIntent(InboxIntent.AtTop(true))
                    list.animateScrollToItem(0)
                }
            }
        }
    }
    InboxConfirmationDialog(state.confirmation, act)
}

/** A readable column in the middle of a tablet. */
internal fun Modifier.column(): Modifier = widthIn(max = OnvoSize.readable).fillMaxWidth()

private fun LazyListScope.content(
    state: InboxState,
    onIntent: (InboxIntent) -> Unit,
    act: (InboxRowIntent) -> Unit,
    doors: InboxDoors,
    chosen: Route?,
) {
    inboxRows(
        list = state.list,
        context = InboxMenuContext(state.hasPlus, state.blocked),
        onRetry = { onIntent(InboxIntent.Retry) },
        onLoadMore = { onIntent(InboxIntent.LoadMore) },
        onIntent = act,
        isSearching = state.isSearching,
        chosen = chosen,
    ) {
        if (state.isSearching) {
            if (state.people.isEmpty()) NoMatches(state, onIntent)
        } else {
            InboxStart(state.filter, state.viewer, doors)
        }
    }
    if (state.people.isNotEmpty()) {
        item("people-title") {
            Text(
                tr("inbox.list.people"),
                Modifier
                    .column()
                    .padding(horizontal = OnvoSpacing.page)
                    .padding(top = OnvoSpacing.xl, bottom = OnvoSpacing.xs)
                    .semantics { heading() },
                style = OnvoTheme.type.label,
                color = OnvoTheme.colors.textSecondary,
            )
        }
        items(state.people, key = { "person-${it.id}" }, contentType = { "person" }) { person ->
            PersonRow(
                person,
                Modifier.animateItem().column().padding(horizontal = OnvoSpacing.page),
                avatarSize = InboxPictureSize,
                onClick = { onIntent(InboxIntent.Write(person)) },
            )
        }
    }
}

@Composable
private fun NoMatches(
    state: InboxState,
    onIntent: (InboxIntent) -> Unit,
) {
    EmptyState(
        art = EmptyArt.Search,
        title = tr("inbox.list.noMatches"),
        message = tr("inbox.list.noMatchesHint"),
        modifier = Modifier.padding(top = OnvoSpacing.xl),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm), horizontalAlignment = Alignment.CenterHorizontally) {
            if (state.list.hasMore) {
                OnvoButton(tr("inbox.list.searchOlder"), { onIntent(InboxIntent.LoadMore) }, isLoading = state.list.isLoadingMore)
            }
            OnvoButton(tr("inbox.list.clearFilters"), { onIntent(InboxIntent.ClearSearch) }, kind = ButtonKind.Secondary)
        }
    }
}

@Composable
private fun NewsPill(
    isVisible: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    AnimatedVisibility(
        visible = isVisible,
        modifier = modifier,
        enter = fadeIn(OnvoMotion.fade()) + slideInVertically(OnvoMotion.layout()) { -it },
        exit = fadeOut(OnvoMotion.fade()) + slideOutVertically(OnvoMotion.layout()) { -it },
    ) {
        OnvoButton(tr("inbox.list.showUpdates"), onClick, icon = OnvoIcon.ArrowUp, kind = ButtonKind.Glass, size = ButtonSize.Small)
    }
}

@Composable
private fun InboxBar(
    state: InboxState,
    doors: InboxDoors,
    bar: InboxBarDoors,
    list: LazyListState,
) {
    var isOpen by remember { mutableStateOf(false) }
    OnvoTopBar(tr("inbox.title"), state = rememberTopBarState(list)) {
        IconButton(OnvoIcon.Compose, tr("inbox.list.new"), doors.onWrite)
        IconButton(OnvoIcon.Link, tr("inbox.link.share"), doors.onShareLink)
        IconButton(OnvoIcon.Bell, tr("shell.nav.notifications"), bar.onNotifications, badge = state.notificationCount)
        Box {
            IconButton(OnvoIcon.More, tr("inbox.list.options"), { isOpen = true })
            OnvoMenu(
                isOpen = isOpen,
                onDismiss = { isOpen = false },
                items =
                    listOf(
                        MenuEntry(tr("inbox.list.newGroup"), OnvoIcon.People, onClick = doors.onNewGroup),
                        MenuEntry(
                            counted("inbox.tab.archive", state.archivedCount),
                            OnvoIcon.Archive,
                            startsSection = true,
                            onClick = bar.onArchive,
                        ),
                        MenuEntry(counted("inbox.tab.sent", state.sentCount), OnvoIcon.Send, onClick = bar.onSent),
                        MenuEntry(tr("settings.inboxPrefs.title"), OnvoIcon.Sliders, startsSection = true, onClick = bar.onSettings),
                    ),
            )
        }
    }
}

/** A menu has no place for a badge, so the number stands behind the name. */
@Composable
private fun counted(
    key: String,
    count: Int,
): String = if (count > 0) tr(key) + " · " + OnvoFormat.compact(count) else tr(key)

@Composable
private fun InboxFilter.title(): String = tr(
    when (this) {
        InboxFilter.All -> "inbox.filter.all"
        InboxFilter.Chats -> "inbox.filter.chats"
        InboxFilter.Anonymous -> "inbox.filter.anonymous"
        InboxFilter.Groups -> "inbox.filter.groups"
        InboxFilter.Games -> "inbox.filter.games"
    },
)
