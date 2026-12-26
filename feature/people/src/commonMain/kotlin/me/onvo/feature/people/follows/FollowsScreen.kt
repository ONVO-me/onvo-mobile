package me.onvo.feature.people.follows

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.persistentListOf
import me.onvo.core.error.isNotFound
import me.onvo.core.error.isOffline
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.Choice
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.PullToRefresh
import me.onvo.design.components.SwipeAction
import me.onvo.design.components.SwipeActions
import me.onvo.design.components.SwipeTone
import me.onvo.design.components.TabsArrangement
import me.onvo.design.components.UnderlineTabs
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.people.Author
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.shared.people.FollowButton
import me.onvo.shared.people.PersonRow
import me.onvo.shared.people.RemoveFollowerDialog
import me.onvo.shared.people.leftToRight
import me.onvo.shared.people.list.PeopleSkeleton
import me.onvo.shared.people.list.people
import me.onvo.shared.people.rememberPeopleActions
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
internal fun FollowsRoot(
    username: String,
    side: FollowsSide,
) {
    val model = koinViewModel<FollowsViewModel> { parametersOf(username, side) }
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    LifecycleResumeEffect(model) {
        model.onIntent(FollowsIntent.Appear)
        onPauseOrDispose {}
    }
    LaunchedEffect(model) {
        model.effects.collect { effect ->
            when (effect) {
                FollowsEffect.Close -> navigator.back()
            }
        }
    }
    FollowsScreen(state, model::onIntent)
}

@Composable
internal fun FollowsScreen(
    state: FollowsState,
    onIntent: (FollowsIntent) -> Unit,
) {
    val navigator = LocalNavigator.current
    val error = state.error
    OnvoPage(
        topBar = { OnvoTopBar("@${state.username}".leftToRight(), onBack = navigator::back) },
    ) { padding ->
        when {
            !state.isMember ->
                Center(padding) {
                    EmptyState(
                        tr("shell.guest.profile.title"),
                        art = EmptyArt.People,
                        message = tr("shell.guest.profile.message"),
                    ) { OnvoButton(tr("shell.guest.signIn"), { navigator.asMember(SignInReason.Follow) {} }) }
                }
            error == null -> Lists(state, padding, onIntent)
            error.isNotFound ->
                Center(padding) {
                    EmptyState(tr("profile.notFound.title"), art = EmptyArt.Search, message = tr("profile.notFound.message"))
                }
            else ->
                Center(padding) {
                    EmptyState(
                        tr(if (error.isOffline) "profile.offline.title" else "people.error"),
                        art = if (error.isOffline) EmptyArt.Offline else EmptyArt.Broken,
                        message = tr(if (error.isOffline) "ui.failure.offline.message" else "error.hint"),
                    ) {
                        OnvoButton(
                            tr("timeline.retry"),
                            { onIntent(FollowsIntent.Retry(state.side)) },
                            icon = OnvoIcon.Refresh,
                            kind = ButtonKind.Secondary,
                        )
                    }
                }
        }
    }
}

@Composable
private fun Center(
    padding: PaddingValues,
    content: @Composable () -> Unit,
) = Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) { content() }

@Composable
private fun Lists(
    state: FollowsState,
    padding: PaddingValues,
    onIntent: (FollowsIntent) -> Unit,
) {
    val sides = FollowsSide.entries
    val pager = rememberPagerState(sides.indexOf(state.side)) { sides.size }
    var removing by remember { mutableStateOf<Author?>(null) }
    // A swipe and a tab lead to the same side, whichever comes first.
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { onIntent(FollowsIntent.Show(sides[it])) } }
    LaunchedEffect(state.side) { if (pager.currentPage != sides.indexOf(state.side)) pager.animateScrollToPage(sides.indexOf(state.side)) }
    Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
        UnderlineTabs(
            selection = state.side,
            choices =
                persistentListOf(
                    Choice(FollowsSide.Followers, tabTitle("profile.followersLabel", state.followerCount)),
                    Choice(FollowsSide.Following, tabTitle("profile.followingLabel", state.followingCount)),
                ),
            onSelect = { onIntent(FollowsIntent.Show(it)) },
            arrangement = TabsArrangement.Equal,
        )
        HorizontalPager(pager, Modifier.fillMaxSize(), key = { sides[it] }) { page ->
            val side = sides[page]
            Side(state, side, padding, onIntent, onRemove = { removing = it })
        }
    }
    val actions = rememberPeopleActions()
    removing?.let { person ->
        RemoveFollowerDialog(person, onDismiss = { removing = null }, onConfirm = { actions.removeFollower(person) })
    }
}

/** "12.4K Followers": the bubble of a tab stops at 99. */
@Composable
private fun tabTitle(
    key: String,
    count: Int?,
): String = if (count == null) tr(key) else "${OnvoFormat.compact(count)} ${tr(key)}"

@Composable
private fun Side(
    state: FollowsState,
    side: FollowsSide,
    padding: PaddingValues,
    onIntent: (FollowsIntent) -> Unit,
    onRemove: (Author) -> Unit,
) {
    val list = state.list(side)
    val removes = state.isOwn && side == FollowsSide.Followers
    PullToRefresh(list, { onIntent(FollowsIntent.Refresh(side)) }) {
        LazyColumn(
            Modifier.fillMaxSize(),
            rememberLazyListState(),
            contentPadding = PaddingValues(top = OnvoSpacing.sm, bottom = padding.calculateBottomPadding() + OnvoSpacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (state.followerCount == null) {
                item("waiting") { PeopleSkeleton() }
                return@LazyColumn
            }
            people(
                list,
                onSeen = { onIntent(FollowsIntent.Seen(side, it)) },
                onRetry = { onIntent(FollowsIntent.Retry(side)) },
                onMore = { onIntent(FollowsIntent.More(side)) },
                empty = { Empty(side, state.isOwn) },
            ) { person ->
                if (!removes) {
                    PersonRow(person, detail = person.bio) { FollowButton(person) }
                } else {
                    val remove = SwipeAction(tr("privacy.remove"), OnvoIcon.PersonRemove, SwipeTone.Danger) { onRemove(person) }
                    SwipeActions(end = persistentListOf(remove)) {
                        PersonRow(person, detail = person.bio) { RemoveButton(person) { onRemove(person) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoveButton(
    person: Author,
    onClick: () -> Unit,
) {
    val label = "${tr("privacy.remove")}, ${person.name}"
    OnvoButton(
        tr("privacy.remove"),
        onClick,
        Modifier.semantics { contentDescription = label },
        kind = ButtonKind.Secondary,
        size = ButtonSize.Small,
    )
}

@Composable
private fun Empty(
    side: FollowsSide,
    isOwn: Boolean,
) {
    val navigator = LocalNavigator.current
    when {
        side == FollowsSide.Followers && isOwn ->
            EmptyState(tr("people.followers.empty"), art = EmptyArt.People, message = tr("people.followers.emptyOwn")) {
                OnvoButton(tr("profile.empty.answers.share"), { navigator.present(Sheet.MyLink) }, icon = OnvoIcon.Share)
            }
        side == FollowsSide.Followers -> EmptyState(tr("people.followers.empty"), art = EmptyArt.People)
        isOwn ->
            EmptyState(tr("people.following.emptyOwn"), art = EmptyArt.People) {
                OnvoButton(tr("people.find"), { navigator.open(Route.Search) }, icon = OnvoIcon.Search)
            }
        else -> EmptyState(tr("people.following.empty"), art = EmptyArt.People)
    }
}
