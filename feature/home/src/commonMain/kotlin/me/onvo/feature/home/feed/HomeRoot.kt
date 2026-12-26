package me.onvo.feature.home.feed

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.onvo.core.error.text
import me.onvo.design.controls.LocalToasts
import me.onvo.domain.live.AccountBadges
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.navigation.AppLink.HomeFeed
import me.onvo.navigation.AppTab
import me.onvo.navigation.ComposeDraft
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.ShareKind
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.shared.posts.list.PostRow
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun HomeRoot() {
    val session by koinInject<SessionStore>().state.collectAsStateWithLifecycle()
    // Somebody who signs in gets another Home, and nothing of the last account stays.
    val model = koinViewModel<HomeViewModel>(key = "home/${session.member?.id ?: "guest"}")
    val state by model.state.collectAsStateWithLifecycle()
    val badges by koinInject<AccountBadges>().counts.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val feed by navigator.homeFeed.collectAsStateWithLifecycle()
    val toasts = LocalToasts.current
    val scope = rememberCoroutineScope()
    val lists = rememberHomeLists()
    val header = rememberHomeHeaderState()

    fun open(): HomeFeed = if (state.isMember) state.feed else HomeFeed.ForYou

    fun toTop() {
        val list = if (state.isMember) lists.of(open()) else lists.latest
        if (list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset < 100) {
            model.onIntent(HomeIntent.Refresh(open()))
        } else {
            scope.launch {
                header.show()
                // From far down the way is not worth watching.
                if (list.firstVisibleItemIndex > 12) list.scrollToItem(12)
                list.animateScrollToItem(0)
            }
        }
    }
    LaunchedEffect(model, feed) { model.onIntent(HomeIntent.Show(feed)) }
    LaunchedEffect(model) { navigator.retaps(AppTab.Home).collect { toTop() } }
    LaunchedEffect(model) {
        model.effects.collect { effect ->
            when (effect) {
                is HomeEffect.ScrollToTop ->
                    scope.launch {
                        header.show()
                        lists.of(effect.feed).scrollToItem(0)
                    }
                is HomeEffect.RefreshFailed -> toasts.error(effect.error.text())
            }
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        val list = if (state.isMember) lists.of(open()) else lists.latest
        model.onIntent(
            HomeIntent.AppLeft(
                list.layoutInfo.visibleItemsInfo
                    .mapNotNull { PostRow.messageId(it.key) }
                    .lastOrNull(),
            ),
        )
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { model.onIntent(HomeIntent.AppCameBack) }

    fun compose(draft: ComposeDraft) = navigator.asMember(SignInReason.Post) { navigator.present(Sheet.Compose(draft)) }

    val actions =
        HomeActions(
            prompt =
                PromptActions(
                    onWrite = { compose(ComposeDraft()) },
                    onPhoto = { compose(ComposeDraft(startsWithPhotos = true)) },
                    onGame = { compose(ComposeDraft(kind = ShareKind.Game)) },
                    onRoom = { compose(ComposeDraft(kind = ShareKind.Room)) },
                    onMe = { navigator.open(null, AppTab.You) },
                ),
            onSearch = { navigator.open(Route.Search) },
            onNotifications = { navigator.asMember(SignInReason.Notifications) { navigator.open(Route.Notifications) } },
            onFeed = { chosen -> if (chosen == feed) toTop() else navigator.show(chosen) },
            onTop = ::toTop,
        )
    HomeScreen(
        state = state,
        onIntent = model::onIntent,
        actions = actions,
        events = { model.list(it).events },
        latestEvents = model.latest.events,
        visits = { model.list(it).visits },
        lists = lists,
        header = header,
        unread = badges.notificationBadge,
    )
}
