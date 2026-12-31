package me.onvo.feature.profile.page

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.paging.PagedState
import me.onvo.design.components.Choice
import me.onvo.design.components.PullToRefresh
import me.onvo.design.components.UnderlineTabs
import me.onvo.design.controls.OnvoPage
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.posts.Post
import me.onvo.feature.profile.page.ProfileContract.Intent
import me.onvo.feature.profile.page.ProfileContract.Presence
import me.onvo.feature.profile.page.ProfileContract.State
import me.onvo.shared.posts.desk.PostDesk
import me.onvo.shared.posts.list.PostListEvents
import me.onvo.shared.posts.list.postItems
import me.onvo.shared.posts.list.readable

/** The posts of the open tab. */
class ProfileFeed(
    val posts: PagedState<Post>,
    val events: PostListEvents = PostListEvents(),
)

/** What only the caller can draw or do. */
class ProfileParts(
    val scroll: ProfileScroll,
    /** Null on the You tab. */
    val onBack: (() -> Unit)?,
    val doors: ProfileDoors = ProfileDoors(),
    val unread: Int = 0,
    /** The box for a question, below the buttons of somebody else. */
    val askBox: @Composable (Modifier) -> Unit = {},
    /** The ways to everything else, below the buttons of the You tab. */
    val shortcuts: @Composable (Modifier) -> Unit = {},
)

/** The profile itself: art, person, buttons, question box, then the lists under tabs that stay below the bar. */
@Composable
fun ProfileScreen(
    state: State,
    feed: ProfileFeed?,
    presence: Presence?,
    parts: ProfileParts,
    onIntent: (Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scroll = parts.scroll
    val problem = state.problem
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val barBottom = insets.calculateTopPadding() + ProfileBarHeight
    BoxWithConstraints(modifier.fillMaxSize()) {
        val pageWidth = maxWidth
        val hasArt = problem == null && state.band != ProfileBand.None
        val bandHeight = if (hasArt) ProfileBand.height(pageWidth) else 0.dp
        with(LocalDensity.current) { scroll.measure(barBottom.toPx(), if (hasArt) (bandHeight - 24.dp).toPx() else 0f) }
        val hasTabs = problem == null && state.isOpen
        val arePinned by remember(scroll, hasTabs) { derivedStateOf { hasTabs && scroll.areTabsPinned } }
        val isCovering by remember(scroll, problem) { derivedStateOf { problem == null && scroll.isCovering } }
        val isCollapsed by remember(scroll, problem) { derivedStateOf { problem == null && scroll.isCollapsed } }
        val tabs: @Composable () -> Unit = {
            ProfileTabs(state) { tab ->
                if (tab == state.tab) scroll.toTabs() else scroll.leave(state.tab, tab)
                onIntent(Intent.Choose(tab))
            }
        }
        OnvoPage(
            topBar = {
                ProfileTopBar(
                    isCovering = isCovering,
                    name = state.shownPerson?.name?.takeIf { isCollapsed },
                    onBack = parts.onBack,
                    tabs = tabs.takeIf { arePinned },
                ) { surface ->
                    if (state.isSelf) {
                        OwnBarActions(surface, parts.unread)
                    } else if (isCollapsed && presence != null) {
                        JoinButton(presence.action, { parts.doors.room(presence) })
                    }
                }
            },
        ) { padding ->
            if (problem != null) {
                ProfileMissing(problem, { onIntent(Intent.Appeared) }, Modifier.padding(padding))
                return@OnvoPage
            }
            PostDesk {
                PullToRefresh(state.isRefreshing, { onIntent(Intent.Refresh) }, topInset = barBottom) {
                    ProfileList(state, feed, presence, parts, onIntent, tabs, pageWidth, bandHeight, barBottom, padding)
                }
            }
        }
    }
}

@Composable
private fun ProfileList(
    state: State,
    feed: ProfileFeed?,
    presence: Presence?,
    parts: ProfileParts,
    onIntent: (Intent) -> Unit,
    tabs: @Composable () -> Unit,
    pageWidth: Dp,
    bandHeight: Dp,
    barBottom: Dp,
    padding: PaddingValues,
) {
    val profile = state.profile
    val columns = gameColumns(pageWidth, LocalDensity.current.fontScale)
    LazyColumn(
        Modifier.fillMaxSize(),
        parts.scroll.list,
        contentPadding = PaddingValues(bottom = padding.calculateBottomPadding() + OnvoSpacing.xxl),
    ) {
        item(key = "header", contentType = "header") {
            ProfileHeader(state, presence, parts, onIntent, pageWidth, bandHeight, barBottom)
        }
        if (profile == null) return@LazyColumn
        if (!state.isOpen) {
            item(key = "closed", contentType = "closed") { ProfileClosed(state.access, Modifier.padding(top = OnvoSpacing.lg)) }
            return@LazyColumn
        }
        item(
            key = "tabs",
            contentType = "tabs",
        ) { Box(Modifier.background(OnvoTheme.colors.canvas).padding(top = OnvoSpacing.sm)) { tabs() } }
        when {
            state.tab == ProfileTab.About ->
                item(key = "about", contentType = "about") {
                    ProfileAbout(profile, Modifier.readable().padding(OnvoSpacing.page))
                }
            state.tab == ProfileTab.Games ->
                gameRows(
                    games = state.games,
                    list = state.gamesList,
                    columns = columns,
                    isSelf = state.isSelf,
                    onShown = { onIntent(Intent.GameAppeared(it)) },
                    onMore = { onIntent(Intent.MoreGames) },
                    onPin = { game, isPinned -> onIntent(Intent.Pin(game.id, isPinned)) },
                )
            feed != null -> {
                // Without posts the empty state offers the same.
                if (state.tab == ProfileTab.Posts && state.isSelf && feed.posts.items.isNotEmpty()) {
                    item(key = "prompt", contentType = "prompt") {
                        PromptRow(
                            profile.author,
                            parts.doors.write,
                            parts.doors.photo,
                            Modifier.readable().padding(horizontal = OnvoSpacing.page).padding(top = OnvoSpacing.md),
                        )
                    }
                }
                postItems(feed.posts, feed.events) { ProfileEmpty(state.tab, profile.username, state.isSelf, look = profile.look) }
            }
        }
    }
}

@Composable
private fun ProfileTabs(
    state: State,
    onChoose: (ProfileTab) -> Unit,
) = UnderlineTabs(
    modifier = Modifier.readable(),
    selection = state.tab,
    choices =
        state.tabs
            .map {
                Choice(
                    it,
                    tr(it.title),
                    count =
                        if (it == ProfileTab.Games) state.games.shown.size else 0,
                )
            }.toImmutableList(),
    onSelect = onChoose,
)
