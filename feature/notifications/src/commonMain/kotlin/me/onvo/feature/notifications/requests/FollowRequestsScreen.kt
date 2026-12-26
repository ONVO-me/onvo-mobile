package me.onvo.feature.notifications.requests

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.ErrorState
import me.onvo.design.components.InlineErrorState
import me.onvo.design.components.LoadMoreFooter
import me.onvo.design.components.LocalIsOnline
import me.onvo.design.components.OfflineBanner
import me.onvo.design.components.PullToRefresh
import me.onvo.design.components.SkeletonList
import me.onvo.design.components.SkeletonRow
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.controls.rememberTopBarState
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.people.Author
import me.onvo.feature.notifications.AlertMessage
import me.onvo.feature.notifications.RowCard
import me.onvo.feature.notifications.list.FaceSize
import me.onvo.feature.notifications.say
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun FollowRequestsRoot() {
    val model = koinViewModel<FollowRequestsViewModel>()
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    LaunchedEffect(model) {
        model.effects.collect { message ->
            toasts.say(message) { if (message is AlertMessage.Declined) model.onIntent(FollowRequestsIntent.Undo(message.person)) }
        }
    }
    FollowRequestsScreen(state, model::onIntent, navigator::back) { navigator.open(Route.Profile(it.username)) }
}

/** Everybody who asks to follow. */
@Composable
internal fun FollowRequestsScreen(
    state: FollowRequestsState,
    onIntent: (FollowRequestsIntent) -> Unit,
    onBack: () -> Unit = {},
    onOpen: (Author) -> Unit = {},
) {
    val place = rememberLazyListState()
    val rows = state.requests.rows
    val list = state.requests.list
    OnvoPage(topBar = { OnvoTopBar(tr("privacy.requests"), onBack = onBack, state = rememberTopBarState(place)) }) { padding ->
        PullToRefresh(
            state.isRefreshing,
            { onIntent(FollowRequestsIntent.Refresh) },
            enabled = !list.isFirstLoad,
            topInset = padding.calculateTopPadding(),
        ) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val side = Modifier.padding(horizontal = maxOf(OnvoSpacing.page, (maxWidth - OnvoSize.readable) / 2))
                LazyColumn(Modifier.fillMaxSize(), place, padding) {
                    item("news") {
                        val error = list.refreshError
                        if (!LocalIsOnline.current && rows.isNotEmpty()) {
                            OfflineBanner(side)
                        } else if (error != null && rows.isNotEmpty()) {
                            InlineErrorState(error, { onIntent(FollowRequestsIntent.Refresh) }, side)
                        }
                    }
                    when {
                        list.isFirstLoad && rows.isEmpty() ->
                            item("loading") {
                                RowCard(isFirst = true, isLast = true, side.padding(top = OnvoSpacing.md)) {
                                    SkeletonList(7, Modifier.padding(vertical = OnvoSpacing.lg), spacing = OnvoSpacing.xl) {
                                        SkeletonRow(avatar = FaceSize, margin = 14.dp)
                                    }
                                }
                            }
                        list.error != null ->
                            item("failed") {
                                ErrorState(
                                    list.error,
                                    Modifier.fillMaxWidth().padding(top = OnvoSpacing.xxl),
                                    { onIntent(FollowRequestsIntent.Retry) },
                                )
                            }
                        rows.isEmpty() && !list.hasMore ->
                            item("empty") {
                                EmptyState(
                                    tr("alerts.requests.empty"),
                                    Modifier.fillMaxWidth().padding(top = OnvoSpacing.xxl),
                                    art = EmptyArt.People,
                                    message = tr("alerts.requests.empty.text"),
                                )
                            }
                        else ->
                            itemsIndexed(rows, { _, row -> row.person.id }) { index, row ->
                                LaunchedEffect(row.person.id) { onIntent(FollowRequestsIntent.Seen(row.person)) }
                                val moves = Modifier.animateItem(OnvoMotion.fade(), OnvoMotion.layout(), OnvoMotion.fade())
                                RowCard(
                                    isFirst = index == 0,
                                    isLast = index == rows.lastIndex,
                                    side.padding(top = if (index == 0) OnvoSpacing.md else 0.dp).then(moves),
                                ) {
                                    RequestRowView(
                                        row,
                                        onOpen,
                                        onApprove = { onIntent(FollowRequestsIntent.Approve(it)) },
                                        onDecline = { onIntent(FollowRequestsIntent.Decline(it)) },
                                    )
                                }
                            }
                    }
                    if (list.items.isNotEmpty()) {
                        item(
                            "end",
                        ) { LoadMoreFooter(list, { onIntent(FollowRequestsIntent.LoadMore) }, side.padding(top = OnvoSpacing.sm)) }
                    }
                }
            }
        }
    }
}
