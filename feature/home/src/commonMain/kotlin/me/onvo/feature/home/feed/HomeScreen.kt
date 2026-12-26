package me.onvo.feature.home.feed

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import me.onvo.core.paging.PagedState
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.OfflineBanner
import me.onvo.design.components.PullToRefresh
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoPage
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.domain.posts.FeedVisits
import me.onvo.domain.posts.Post
import me.onvo.navigation.AppLink.HomeFeed
import me.onvo.navigation.Slot
import me.onvo.navigation.SlotContent
import me.onvo.shared.people.list.SuggestedPeople
import me.onvo.shared.posts.list.PostList
import me.onvo.shared.posts.list.PostListEvents
import me.onvo.shared.posts.list.readable

/** Where the taps of Home lead that are not about a post. */
internal class HomeActions(
    val prompt: PromptActions = PromptActions(),
    val onSearch: () -> Unit = {},
    val onNotifications: () -> Unit = {},
    val onFeed: (HomeFeed) -> Unit = {},
    val onTop: () -> Unit = {},
)

/** The places of the lists, one for each feed, so that both keep theirs. */
@Stable
internal class HomeLists(
    val forYou: LazyListState,
    val following: LazyListState,
    val latest: LazyListState,
) {
    fun of(feed: HomeFeed): LazyListState = if (feed == HomeFeed.ForYou) forYou else following
}

@Composable
internal fun rememberHomeLists(): HomeLists {
    val forYou = rememberLazyListState()
    val following = rememberLazyListState()
    val latest = rememberLazyListState()
    return remember { HomeLists(forYou, following, latest) }
}

/** The first tab: what people post and play, and the place to share something yourself. */
@Composable
internal fun HomeScreen(
    state: HomeState,
    onIntent: (HomeIntent) -> Unit,
    actions: HomeActions,
    events: (HomeFeed) -> PostListEvents = { PostListEvents() },
    latestEvents: PostListEvents = PostListEvents(),
    visits: (HomeFeed) -> FeedVisits? = { null },
    lists: HomeLists = rememberHomeLists(),
    header: HomeHeaderState = rememberHomeHeaderState(),
    unread: Int = 0,
) {
    val list = if (state.isMember) lists.of(state.feed) else lists.latest
    val isCovering by remember(list) { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0 } }
    // Another feed begins with its bar.
    LaunchedEffect(state.feed) { header.show() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val hasSide = state.isMember && maxWidth >= HomeSide.minimumPage
        OnvoPage(
            Modifier.nestedScroll(header),
            topBar = {
                HomeHeader(
                    header = header,
                    isCovering = isCovering,
                    feed = state.feed.takeIf { state.isMember },
                    unread = unread,
                    onFeed = actions.onFeed,
                    onTop = actions.onTop,
                    onSearch = actions.onSearch,
                    onNotifications = actions.onNotifications,
                    side = if (hasSide) HomeSide.width else 0.dp,
                )
            },
        ) { padding ->
            if (state.me == null) {
                GuestFeed(state, onIntent, latestEvents, lists.latest, actions, padding)
            } else {
                // Only the open feed is composed. Its place is kept by its own list state.
                val holder = rememberSaveableStateHolder()
                Row {
                    Box(Modifier.weight(1f)) {
                        holder.SaveableStateProvider(state.feed.name) {
                            MemberFeed(
                                state = state,
                                hasSide = hasSide,
                                onIntent = onIntent,
                                events = events(state.feed),
                                visits = visits(state.feed),
                                list = lists.of(state.feed),
                                actions = actions,
                                padding = padding,
                            )
                        }
                    }
                    if (hasSide) HomeSide(state.suggested, padding)
                }
            }
        }
    }
}

@Composable
private fun MemberFeed(
    state: HomeState,
    hasSide: Boolean,
    onIntent: (HomeIntent) -> Unit,
    events: PostListEvents,
    visits: FeedVisits?,
    list: LazyListState,
    actions: HomeActions,
    padding: PaddingValues,
) {
    val me = state.me ?: return
    val feed = state.feed
    val posts = state.posts(feed)
    val isAtTop by remember(list) { derivedStateOf { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset < 100 } }
    LaunchedEffect(feed, isAtTop) { onIntent(HomeIntent.AtTop(feed, isAtTop)) }
    Box(Modifier.fillMaxSize()) {
        PullToRefresh(feed in state.renewing, { onIntent(HomeIntent.Refresh(feed)) }, topInset = padding.calculateTopPadding()) {
            PostList(
                state = posts,
                events = events,
                listState = list,
                contentPadding = padding,
                visits = visits,
                header = { memberHeader(me, posts, actions, showsRooms = feed == HomeFeed.ForYou && !hasSide) },
                extra = if (hasSide) emptyMap() else suggestions(state, feed, posts),
                empty = { Empty(state, feed, actions) },
            )
        }
        NewPosts(feed in state.newPosts, Modifier.align(Alignment.TopCenter).padding(padding)) { onIntent(HomeIntent.ShowNewPosts(feed)) }
        ComposeButton(list, padding, Modifier.align(Alignment.BottomEnd), actions.prompt.onWrite)
    }
}

private const val PROMPT = "home-prompt"

private fun LazyListScope.memberHeader(
    me: Author,
    posts: PagedState<Post>,
    actions: HomeActions,
    showsRooms: Boolean,
) {
    item(key = "home-stories", contentType = "home-stories") {
        Column {
            // Without saved posts the page below says it.
            if (posts.items.isNotEmpty()) OfflineBanner(text = tr("feed.home.offline"))
            SlotContent(Slot.HomeStories)
        }
    }
    item(key = PROMPT, contentType = PROMPT) {
        PromptRow(me, actions.prompt, Modifier.readable().padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.xs))
    }
    if (showsRooms) item(key = "home-rooms", contentType = "home-rooms") { SlotContent(Slot.OpenRooms) }
}

/** People come after the fourth post, or after the last one of a short feed. */
private fun suggestions(
    state: HomeState,
    feed: HomeFeed,
    posts: PagedState<Post>,
): Map<Int, @Composable LazyItemScope.() -> Unit> {
    val suggested = state.suggested
    if (suggested == null || feed != HomeFeed.ForYou || posts.items.isEmpty()) return emptyMap()
    return mapOf(minOf(4, posts.items.size) to { SuggestedPeople(suggested, Modifier.readable().padding(vertical = OnvoSpacing.lg)) })
}

@Composable
private fun Empty(
    state: HomeState,
    feed: HomeFeed,
    actions: HomeActions,
) {
    if (feed == HomeFeed.ForYou) {
        FirstPostInvitation(actions.prompt.onWrite, actions.prompt.onGame)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl)) {
        EmptyState(tr("feed.empty.following.title"), art = EmptyArt.People, message = tr("feed.empty.following.text")) {
            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm), horizontalAlignment = Alignment.CenterHorizontally) {
                OnvoButton(tr("people.find"), actions.onSearch, icon = OnvoIcon.Search)
                OnvoButton(tr("feed.home.forYou"), { actions.onFeed(HomeFeed.ForYou) }, kind = ButtonKind.Plain)
            }
        }
        state.suggested?.let { SuggestedPeople(it) }
    }
}

/** What somebody without an account sees: the newest public posts. */
@Composable
private fun GuestFeed(
    state: HomeState,
    onIntent: (HomeIntent) -> Unit,
    events: PostListEvents,
    list: LazyListState,
    actions: HomeActions,
    padding: PaddingValues,
) {
    PullToRefresh(HomeFeed.ForYou in state.renewing, {
        onIntent(HomeIntent.Refresh(HomeFeed.ForYou))
    }, topInset = padding.calculateTopPadding()) {
        PostList(
            state = state.latest,
            events = events,
            listState = list,
            contentPadding = padding,
            header = { item(key = "home-offline") { if (state.latest.items.isNotEmpty()) OfflineBanner(text = tr("feed.home.offline")) } },
            empty = { FirstPostInvitation(actions.prompt.onWrite, onGame = null) },
        )
    }
}

@Composable
private fun NewPosts(
    isVisible: Boolean,
    modifier: Modifier,
    onShow: () -> Unit,
) {
    AnimatedVisibility(
        isVisible,
        modifier.padding(top = OnvoSpacing.sm),
        enter = OnvoTheme.motion.appear,
        exit = OnvoTheme.motion.disappear,
    ) {
        OnvoButton(tr("feed.home.newPosts"), onShow, icon = OnvoIcon.ArrowUp, kind = ButtonKind.GlassAction, size = ButtonSize.Small)
    }
}

/** It takes over when the invitation to write has left the screen. */
@Composable
private fun ComposeButton(
    list: LazyListState,
    padding: PaddingValues,
    modifier: Modifier,
    onWrite: () -> Unit,
) {
    val isNeeded by remember(list) {
        derivedStateOf {
            val rows = list.layoutInfo.visibleItemsInfo
            rows.isNotEmpty() && list.firstVisibleItemIndex > 0 && rows.none { it.key == PROMPT }
        }
    }
    AnimatedVisibility(
        isNeeded,
        modifier.padding(
            end = padding.calculateEndPadding(LocalLayoutDirection.current) + OnvoSpacing.lg,
            bottom = padding.calculateBottomPadding() + OnvoSpacing.lg,
        ),
        enter = OnvoTheme.motion.appear,
        exit = OnvoTheme.motion.disappear,
    ) { IconButton(OnvoIcon.Compose, tr("shell.compose"), onWrite, surface = IconButtonSurface.GlassAction, size = 56.dp) }
}
