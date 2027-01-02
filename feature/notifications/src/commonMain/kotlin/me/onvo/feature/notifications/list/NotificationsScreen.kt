package me.onvo.feature.notifications.list

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.PullToRefresh
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoDialog
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.controls.rememberTopBarState
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.notifications.NotificationFilter
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.play.openLink
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.feature.notifications.AlertMessage
import me.onvo.feature.notifications.say
import me.onvo.navigation.AppLink
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.SignInReason
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun NotificationsRoot() {
    val model = koinViewModel<NotificationsViewModel>()
    val session = koinInject<SessionStore>()
    val play = koinInject<PlayCenter>()
    val state by model.state.collectAsStateWithLifecycle()
    val guestAvatar by session.guestAvatarUrl.collectAsStateWithLifecycle()
    val account by session.state.collectAsStateWithLifecycle()
    var gift by remember(account.member?.id) { mutableStateOf<NoticeTarget.Gift?>(null) }
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    LifecycleResumeEffect(state.viewer) {
        model.onIntent(NotificationsIntent.Visible(true))
        onPauseOrDispose { model.onIntent(NotificationsIntent.Visible(false)) }
    }
    LaunchedEffect(model, account.member?.id) {
        model.effects.collect { effect ->
            when (effect) {
                is NotificationsEffect.Go ->
                    when (val target = effect.target) {
                        is NoticeTarget.Gift -> gift = target
                        is NoticeTarget.Link -> play.openLink(target.spot)
                        is NoticeTarget.Page -> navigator.open(target.route)
                        is NoticeTarget.Viewer -> navigator.present(target.sheet)
                    }
                is NotificationsEffect.Say ->
                    toasts.say(effect.message) {
                        when (val message = effect.message) {
                            is AlertMessage.Removed -> model.onIntent(NotificationsIntent.UndoRemove(message.notice))
                            is AlertMessage.Declined -> model.onIntent(NotificationsIntent.UndoDecline(message.person))
                            else -> Unit
                        }
                    }
            }
        }
    }
    gift?.let { target ->
        val title = tr("alerts.gift.title")
        val name = target.notice.names(LocalLanguage.current)
        val message = trPlural("alerts.gift.receipt", target.receipt.months, "name" to name)
        OnvoDialog(onDismiss = { gift = null }, label = title) {
            Text(title, style = OnvoTheme.type.title2)
            Text(message, style = OnvoTheme.type.callout)
            OnvoButton(tr("common.done"), { gift = null }, Modifier.fillMaxWidth())
        }
    }
    NotificationsScreen(
        state = state,
        onIntent = model::onIntent,
        onBack = navigator::back,
        onSignIn = { navigator.asMember(SignInReason.Notifications) {} },
        onOpenSettings = { navigator.open(Route.Settings(AppLink.SettingsSection.Notifications)) },
        exits =
            NoticeExits(
                openProfile = { navigator.open(Route.Profile(it.username)) },
                openRequests = { navigator.open(Route.FollowRequests) },
                findPeople = { navigator.open(Route.Search) },
            ),
        guestAvatar = guestAvatar,
    )
}

/** What happened around the viewer: replies, likes, follows, stories, games, and requests to follow. */
@Composable
internal fun NotificationsScreen(
    state: NotificationsState,
    onIntent: (NotificationsIntent) -> Unit,
    onBack: () -> Unit = {},
    onSignIn: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    exits: NoticeExits = NoticeExits(),
    guestAvatar: String? = null,
) {
    // Going back to a chip finds the same place.
    val places = NotificationFilter.chips.associateWith { key(it) { rememberLazyListState() } }
    val place = places.getValue(state.filter)
    val scope = rememberCoroutineScope()
    OnvoPage(
        topBar = {
            OnvoTopBar(tr("notif.title"), onBack = onBack, state = rememberTopBarState(place)) {
                if (state.viewer == Viewer.Member) BarActions(state.hasUnread, onIntent, onOpenSettings)
            }
        },
    ) { padding ->
        when (state.viewer) {
            Viewer.Guest ->
                Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                    EmptyState(tr("notif.title"), art = EmptyArt.Notifications, message = tr("alerts.guest.text")) {
                        OnvoButton(tr("shell.guest.signIn"), onSignIn)
                    }
                }
            else ->
                Columns(state.switches, padding, onIntent, onOpenSettings) { margin ->
                    PullToRefresh(
                        state.isRefreshing,
                        { onIntent(NotificationsIntent.Refresh) },
                        enabled = !state.page.list.isFirstLoad,
                        topInset = padding.calculateTopPadding(),
                    ) {
                        key(state.filter) { NoticeList(state, place, padding, margin, guestAvatar, exits, onIntent) }
                    }
                    Updates(
                        state.hasUpdates,
                        Modifier.align(Alignment.TopCenter).padding(
                            top =
                                padding.calculateTopPadding() + OnvoSpacing.sm,
                        ),
                    ) {
                        scope.launch { place.animateScrollToItem(0) }
                        onIntent(NotificationsIntent.ShowUpdates)
                    }
                }
        }
    }
}

@Composable
private fun RowScope.BarActions(
    hasUnread: Boolean,
    onIntent: (NotificationsIntent) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val haptics = rememberHaptics()
    AnimatedVisibility(hasUnread, enter = fadeIn(OnvoMotion.fade()), exit = fadeOut(OnvoMotion.fade())) {
        IconButton(
            OnvoIcon.CheckDouble,
            tr("alerts.markAll"),
            {
                haptics.success()
                onIntent(NotificationsIntent.MarkAllRead)
            },
        )
    }
    IconButton(OnvoIcon.Settings, tr("notif.settings"), onOpenSettings)
}

/** The list alone, or with the switches beside it where both fit. */
@Composable
private fun Columns(
    switches: NoticeSwitches,
    padding: PaddingValues,
    onIntent: (NotificationsIntent) -> Unit,
    onOpenSettings: () -> Unit,
    list: @Composable BoxScope.(margin: Dp) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val isWide = maxWidth >= SPLIT
        val column = if (isWide) maxWidth - SIDE - OnvoSpacing.xl * 2 else maxWidth
        val margin = maxOf(OnvoSpacing.page, (column - OnvoSize.readable) / 2)
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.width(column).fillMaxHeight()) { list(margin) }
            if (isWide) {
                Box(
                    Modifier
                        .width(SIDE + OnvoSpacing.xl)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(padding)
                        .padding(top = OnvoSpacing.lg, end = OnvoSpacing.xl),
                ) { PreferencesCard(switches, onIntent, onOpenSettings) }
            }
        }
    }
}

/** Something new is above. */
@Composable
private fun Updates(
    isShown: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    AnimatedVisibility(
        isShown,
        modifier.semantics { liveRegion = LiveRegionMode.Polite },
        enter = slideInVertically(OnvoMotion.layout()) { -it } + fadeIn(OnvoMotion.fade()),
        exit = slideOutVertically(OnvoMotion.layout()) { -it } + fadeOut(OnvoMotion.fade()),
    ) {
        OnvoButton(tr("alerts.updates"), onClick, icon = OnvoIcon.ArrowUp, kind = ButtonKind.Inverse, size = ButtonSize.Small)
    }
}

/** From here on the switches fit beside the list. */
private val SPLIT = 960.dp
private val SIDE = 320.dp
