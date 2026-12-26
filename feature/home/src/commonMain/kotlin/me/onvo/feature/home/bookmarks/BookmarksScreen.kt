package me.onvo.feature.home.bookmarks

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.onvo.core.error.text
import me.onvo.core.paging.PagedState
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.PullToRefresh
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.controls.rememberTopBarState
import me.onvo.design.text.tr
import me.onvo.domain.posts.Post
import me.onvo.navigation.AppTab
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.SignInReason
import me.onvo.shared.posts.list.PostList
import me.onvo.shared.posts.list.PostListEvents
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun BookmarksRoot() {
    val navigator = LocalNavigator.current
    val isMember by navigator.isMember.collectAsStateWithLifecycle()
    if (!isMember) {
        BookmarksForGuests(navigator::back) { navigator.asMember(SignInReason.Bookmarks) {} }
        return
    }
    val model = koinViewModel<BookmarksViewModel>()
    val state by model.list.state.collectAsStateWithLifecycle()
    val toasts = LocalToasts.current
    val scope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }
    BookmarksScreen(
        state = state,
        events = model.list.events,
        isRefreshing = isRefreshing,
        onRefresh = {
            scope.launch {
                isRefreshing = true
                model.list.refresh().join()
                isRefreshing = false
                model.list.state.value.refreshError
                    ?.let { toasts.error(it.text()) }
            }
        },
        onDiscover = { navigator.open(null, AppTab.Home) },
        onBack = navigator::back,
    )
}

@Composable
internal fun BookmarksScreen(
    state: PagedState<Post>,
    events: PostListEvents = PostListEvents(),
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    onDiscover: () -> Unit = {},
    onBack: () -> Unit = {},
    list: LazyListState = rememberLazyListState(),
) {
    OnvoPage(topBar = { OnvoTopBar(tr("bookmarks.title"), onBack = onBack, state = rememberTopBarState(list)) }) { padding ->
        PullToRefresh(isRefreshing, onRefresh, topInset = padding.calculateTopPadding()) {
            PostList(state, events, listState = list, contentPadding = padding) {
                EmptyState(tr("feed.empty.saved.title"), art = EmptyArt.Bookmarks, message = tr("feed.empty.saved.text")) {
                    OnvoButton(tr("feed.empty.saved.action"), onDiscover, kind = ButtonKind.Secondary)
                }
            }
        }
    }
}

@Composable
internal fun BookmarksForGuests(
    onBack: () -> Unit,
    onSignIn: () -> Unit,
) {
    OnvoPage(topBar = { OnvoTopBar(tr("bookmarks.title"), onBack = onBack) }) { padding ->
        EmptyState(
            tr("feed.empty.saved.title"),
            Modifier.padding(padding),
            art = EmptyArt.Bookmarks,
            message = tr("feed.empty.saved.text"),
        ) { OnvoButton(tr("shell.guest.signIn"), onSignIn) }
    }
}
