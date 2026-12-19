@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    io.github.nativra.ui.ExperimentalNativraUiApi::class,
)

package me.onvo.ui.feature.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.ui.navigation.AdaptiveTopBar
import io.github.nativra.ui.navigation.UIKitUIBarButtonItem
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator
import io.github.nativra.ui.uikit.UIKitImage
import kotlin.time.Clock
import kotlinx.coroutines.delay
import me.onvo.domain.feature.notifications.NotificationDestination
import me.onvo.domain.repository.NotificationFilter
import me.onvo.platform.system.Haptics
import me.onvo.presentation.feature.notifications.NotificationsContract
import me.onvo.presentation.feature.notifications.NotificationsViewModel
import me.onvo.ui.common.EmptyArt
import me.onvo.ui.common.EmptyStateView
import me.onvo.ui.common.ErrorStateView
import me.onvo.ui.common.LocalOnvoStrings
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.Refreshable
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.resolve
import me.onvo.ui.common.tr
import me.onvo.ui.common.trNow
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

val LocalEnableAlerts = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * Notifications tab mirroring iOS `NotificationsView.swift`:
 * - Inline nav title + trailing gear to notification preferences.
 * - 4 filter chips (`All`, `Replies`, `Likes`, `Follows`) with selection haptics.
 * - Follow requests section (approve/decline/more/retry) on `All` and `Follows`.
 * - Inset-grouped notification cards with 3-avatar grouping, all 9 backend types (incl. bookmark),
 *   swipe-to-delete, and native context actions (mute post, mute actor, turn off, remove) with
 *   toast feedback and optimistic rollback.
 * - Clears tab badge on appear and pull-to-refresh.
 */
@Composable
fun NotificationsRoot(
    onOpen: (NotificationDestination) -> Unit,
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: NotificationsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val strings = LocalOnvoStrings.current
    val haptics: Haptics = koinInject()
    val enableAlerts = LocalEnableAlerts.current
    val listState = rememberLazyListState()
    val pullState = rememberPullToRefreshState()

    val title = tr("notif.title")
    val settingsLabel = tr("settingsNav.notifications")

    LaunchedEffect(viewModel) {
        viewModel.onIntent(NotificationsContract.Intent.OnAppear)
    }

    LaunchedEffect(state.filter) {
        listState.scrollToItem(0)
    }

    var now by remember { mutableStateOf(Clock.System.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            now = Clock.System.now()
        }
    }

    val nearTail by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            total > 0 && last >= total - 3
        }
    }
    LaunchedEffect(nearTail, state.hasMore, state.isLoading, state.isRefreshing, state.isLoadingMore, state.error) {
        if (nearTail && state.hasMore && !state.isLoading && !state.isRefreshing && !state.isLoadingMore && state.error == null) {
            viewModel.onIntent(NotificationsContract.Intent.LoadMore)
        }
    }

    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            is NotificationsContract.Effect.Open -> onOpen(effect.destination)
            NotificationsContract.Effect.Muted -> ToastCenter.success(trNow("notif.mutedSource"))
            is NotificationsContract.Effect.ActorMuted ->
                ToastCenter.success(trNow("notif.muted", "username" to effect.username))
            NotificationsContract.Effect.TurnedOff -> ToastCenter.success(trNow("notif.turnedOff"))
            NotificationsContract.Effect.ReadFailed,
            NotificationsContract.Effect.ActionFailed,
            -> ToastCenter.error(trNow("toast.networkError"))
            is NotificationsContract.Effect.ShowError -> ToastCenter.error(effect.message.resolve(strings))
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(OnvoColor.systemGroupedBackground),
    ) {
        AdaptiveTopBar(
            title = {
                Text(
                    text = title,
                    style = OnvoFont.headline,
                    color = OnvoColor.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            actions = {
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = settingsLabel,
                        tint = OnvoColor.label,
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = OnvoColor.systemGroupedBackground,
                titleContentColor = OnvoColor.label,
            ),
            iosTitle = title,
            iosTrailingItems = listOf(
                UIKitUIBarButtonItem(
                    image = UIKitImage.SystemName("gearshape"),
                    onClick = onOpenSettings,
                    accessibilityLabel = settingsLabel,
                ),
            ),
        )

        Box(Modifier.weight(1f).fillMaxWidth()) {
            Refreshable(
                isRefreshing = state.isRefreshing,
                onRefresh = { viewModel.onIntent(NotificationsContract.Intent.Refresh) },
                state = pullState,
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = OnvoSpacing.lg,
                        end = OnvoSpacing.lg,
                        top = 6.dp,
                        bottom = OnvoSpacing.xl,
                    ),
                    verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                ) {
                    if (enableAlerts != null) {
                        item(key = "__enable_alerts") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(OnvoRadius.lg))
                                    .background(OnvoColor.cardFill),
                                contentAlignment = Alignment.Center,
                            ) {
                                TextButton(onClick = enableAlerts) {
                                    Text(
                                        text = tr("notif.enableAlerts"),
                                        style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                        color = OnvoColor.brand,
                                    )
                                }
                            }
                        }
                    }

                    item(key = "__filters") {
                        FilterChipBar(
                            selected = state.filter,
                            onSelect = { filter ->
                                haptics.selection()
                                viewModel.onIntent(NotificationsContract.Intent.SelectFilter(filter))
                            },
                        )
                    }

                    if (state.showFollowRequests) {
                        item(key = "__requests") {
                            FollowRequestsSection(
                                requests = state.followRequests,
                                hasMore = state.hasMoreRequests,
                                failed = state.requestsFailed,
                                updating = state.updatingRequests,
                                onOpenProfile = { user ->
                                    onOpen(NotificationDestination.Profile(username = user.username, userId = user.id))
                                },
                                onApprove = { userId ->
                                    viewModel.onIntent(
                                        NotificationsContract.Intent.ReviewFollowRequest(userId, approve = true),
                                    )
                                },
                                onDecline = { userId ->
                                    viewModel.onIntent(
                                        NotificationsContract.Intent.ReviewFollowRequest(userId, approve = false),
                                    )
                                },
                                onLoadMore = {
                                    viewModel.onIntent(NotificationsContract.Intent.LoadFollowRequests(more = true))
                                },
                                onRetry = {
                                    viewModel.onIntent(NotificationsContract.Intent.LoadFollowRequests(more = false))
                                },
                            )
                        }
                    }

                    items(state.items, key = { it.id }) { notification ->
                        val dismissState = rememberSwipeToDismissBoxState(
                            confirmValueChange = { value ->
                                if (value == SwipeToDismissBoxValue.EndToStart) {
                                    viewModel.onIntent(NotificationsContract.Intent.Remove(notification.id))
                                    true
                                } else {
                                    false
                                }
                            },
                        )
                        SwipeToDismissBox(
                            state = dismissState,
                            enableDismissFromStartToEnd = false,
                            backgroundContent = {
                                if (dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(OnvoRadius.lg))
                                            .background(OnvoColor.destructive)
                                            .padding(horizontal = OnvoSpacing.lg),
                                        contentAlignment = Alignment.CenterEnd,
                                    ) {
                                        Text(
                                            text = tr("notif.remove"),
                                            style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                            color = Color.White,
                                        )
                                    }
                                } else {
                                    Box(Modifier.fillMaxSize())
                                }
                            },
                        ) {
                            NotificationItem(
                                notification = notification,
                                guestAvatarUrl = state.guestAvatarUrl,
                                onClick = {
                                    haptics.light()
                                    viewModel.onIntent(NotificationsContract.Intent.ItemClicked(notification))
                                },
                                onRemove = {
                                    viewModel.onIntent(NotificationsContract.Intent.Remove(notification.id))
                                },
                                onMute = if (notification.destination is NotificationDestination.Post) {
                                    { viewModel.onIntent(NotificationsContract.Intent.Mute(notification.id)) }
                                } else {
                                    null
                                },
                                onMuteActor = notification.primaryMuteActor()?.let { (actorId, username) ->
                                    { viewModel.onIntent(NotificationsContract.Intent.MuteActor(actorId, username)) }
                                },
                                onTurnOff = if (NotificationsViewModel.hasPreference(notification.kind)) {
                                    { viewModel.onIntent(NotificationsContract.Intent.TurnOff(notification.kind)) }
                                } else {
                                    null
                                },
                                onMarkRead = {
                                    viewModel.onIntent(NotificationsContract.Intent.MarkRead(notification.id))
                                },
                                readPending = notification.id in state.pendingReads,
                                now = now,
                            )
                        }
                    }

                    if (state.isLoading || state.isLoadingMore) {
                        item(key = "__loading") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = OnvoSpacing.md),
                                contentAlignment = Alignment.Center,
                            ) {
                                AdaptiveCircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    color = OnvoColor.brand,
                                )
                            }
                        }
                    } else if (state.error != null && state.items.isNotEmpty()) {
                        item(key = "__retry") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = OnvoSpacing.sm),
                                contentAlignment = Alignment.Center,
                            ) {
                                TextButton(onClick = { viewModel.onIntent(NotificationsContract.Intent.Retry) }) {
                                    Text(
                                        text = tr("timeline.retry"),
                                        style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                        color = OnvoColor.brand,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (state.items.isEmpty() && !state.isLoading && !state.showFollowRequests) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (state.error != null) {
                        ErrorStateView(retry = { viewModel.onIntent(NotificationsContract.Intent.Refresh) })
                    } else {
                        EmptyStateView(
                            art = EmptyArt.Notifications,
                            title = tr("notif.empty"),
                            message = tr("notif.emptyHint"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterChipBar(
    selected: NotificationFilter,
    onSelect: (NotificationFilter) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = OnvoSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        NotificationFilter.entries.forEach { filter ->
            val isSelected = filter == selected
            val labelKey = when (filter) {
                NotificationFilter.All -> "notif.filter.all"
                NotificationFilter.Replies -> "notif.filter.replies"
                NotificationFilter.Likes -> "notif.filter.likes"
                NotificationFilter.Follows -> "notif.filter.follows"
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        if (isSelected) OnvoColor.brand else OnvoColor.label.copy(alpha = 0.06f),
                    )
                    .clickable(role = Role.Tab) { onSelect(filter) }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = tr(labelKey),
                    style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isSelected) Color.White else OnvoColor.label,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun me.onvo.domain.feature.notifications.AppNotification.primaryMuteActor(): Pair<String, String>? {
    if (isGuest) return null
    val first = actors.firstOrNull { it.username.isNotBlank() && it.id.isNotBlank() }
    if (first != null) return first.id to first.username
    val id = actorUserId?.takeIf { it.isNotBlank() } ?: return null
    val username = actorUsername?.takeIf { it.isNotBlank() } ?: return null
    return id to username
}
