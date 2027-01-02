package me.onvo.feature.inbox.list

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import me.onvo.core.text.Strings
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.rooms.RoomsRepository
import me.onvo.feature.inbox.compose.NewMessageSheet
import me.onvo.feature.inbox.groups.GroupEditorSheet
import me.onvo.navigation.AppLink
import me.onvo.navigation.AppTab
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.PublicAddress
import me.onvo.navigation.Route
import me.onvo.navigation.ShareItem
import me.onvo.navigation.ShareRoom
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.platform.system.Clipboard
import me.onvo.shared.cards.picker.GamePicker
import me.onvo.shared.people.handle
import me.onvo.shared.people.toSharePerson
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** The first screen of the Inbox tab. */
@Composable
fun InboxRoot() {
    val isMember by LocalNavigator.current.isMember.collectAsState()
    if (isMember) InboxHome() else InboxSignedOut()
}

private enum class InboxSheet { NewMessage, NewGroup, ShareGame }

@Composable
private fun InboxHome() {
    val model = koinViewModel<InboxViewModel>()
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val clipboard = koinInject<Clipboard>()
    val addresses = koinInject<PublicAddress>()
    val rooms = koinInject<RoomsRepository>()
    val language = LocalLanguage.current
    val list = rememberLazyListState()
    val chosen by navigator.chosen.collectAsState()
    var sheet by rememberSaveable { mutableStateOf<InboxSheet?>(null) }

    LifecycleStartEffect(model) {
        model.onIntent(InboxIntent.Visible(true))
        onStopOrDispose { model.onIntent(InboxIntent.Visible(false)) }
    }
    LaunchedEffect(navigator) {
        navigator.retaps(AppTab.Inbox).collect {
            list.animateScrollToItem(0)
            model.onIntent(InboxIntent.Refresh)
        }
    }
    LaunchedEffect(model) {
        snapshotFlow { state.filter }.distinctUntilChanged().drop(1).collect { list.scrollToItem(0) }
    }
    InboxRowEffects(model.effects) { model.onIntent(InboxIntent.Row(it)) }

    InboxScreen(
        state = state,
        onIntent = model::onIntent,
        list = list,
        chosen = chosen,
        doors =
            InboxDoors(
                onWrite = { sheet = InboxSheet.NewMessage },
                onNewGroup = { sheet = InboxSheet.NewGroup },
                onShareLink = {
                    val viewer = state.viewer
                    val username = viewer?.username?.takeIf { it.isNotEmpty() }
                    if (viewer != null && username != null) {
                        navigator.present(
                            Sheet.Share(
                                ShareItem(
                                    kind = ShareItem.Kind.MessageLink,
                                    author = viewer.toSharePerson(),
                                    url = addresses.ask(username),
                                    text = viewer.bio,
                                ),
                            ),
                        )
                    } else {
                        navigator.present(Sheet.MyLink)
                    }
                },
                onCopyLink = {
                    state.viewer?.username?.takeIf { it.isNotEmpty() }?.let { name ->
                        clipboard.copy(addresses.ask(name))
                        haptics.play(Haptic.Success)
                        toasts.success(Strings.text("share.copied", language))
                    }
                },
                onProfile = { state.viewer?.let { navigator.open(Route.Profile(it.handle)) } },
                onShareGame = { sheet = InboxSheet.ShareGame },
            ),
        bar =
            InboxBarDoors(
                onNotifications = { navigator.open(Route.Notifications) },
                onAnswered = { navigator.open(Route.InboxShelf(AppLink.InboxShelf.Answered)) },
                onArchive = { navigator.open(Route.InboxShelf(AppLink.InboxShelf.Archive)) },
                onSent = { navigator.open(Route.InboxShelf(AppLink.InboxShelf.Sent)) },
                onSettings = { navigator.open(Route.Settings(AppLink.SettingsSection.Inbox)) },
            ),
    )
    when (sheet) {
        InboxSheet.NewMessage ->
            NewMessageSheet(
                onDismiss = { sheet = null },
                onNewGroup = { sheet = InboxSheet.NewGroup },
                onPick = { person ->
                    sheet = null
                    navigator.choose(Route.Direct(person.handle))
                },
            )
        InboxSheet.NewGroup ->
            GroupEditorSheet(
                groupId = null,
                onDismiss = { sheet = null },
                onCreated = { id ->
                    sheet = null
                    navigator.choose(Route.Group(id))
                },
            )
        InboxSheet.ShareGame ->
            GamePicker(
                onPick = { ref ->
                    // The picker has just listed the rooms, so the name of this one is known.
                    val room =
                        ref.room
                            ?.takeIf { ref.kind == GameShareKind.Room }
                            ?.let { id -> rooms.peek(ref.id)?.firstOrNull { it.id == id } }
                    navigator.present(Sheet.ShareGame(ref.id, room?.let { ShareRoom(it.id, it.name) }))
                },
                onDismiss = { sheet = null },
            )
        null -> Unit
    }
}

/** Somebody who looks around has no messages yet. */
@Composable
internal fun InboxSignedOut() {
    val navigator = LocalNavigator.current
    OnvoPage(topBar = { OnvoTopBar(tr("inbox.title")) }) { padding ->
        EmptyState(
            art = EmptyArt.Inbox,
            title = tr("inbox.start.title"),
            message = tr("inbox.list.signedOut"),
            modifier = Modifier.padding(padding).padding(top = OnvoSpacing.xxl),
        ) {
            OnvoButton(tr("auth.login.submit"), { navigator.present(Sheet.SignIn(SignInReason.Messages)) })
        }
    }
}
