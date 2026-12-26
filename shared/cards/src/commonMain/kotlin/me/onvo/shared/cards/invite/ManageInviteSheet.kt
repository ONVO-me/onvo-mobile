package me.onvo.shared.cards.invite

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.onvo.core.state.LoadState
import me.onvo.core.state.value
import me.onvo.core.text.Strings
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.InfoNote
import me.onvo.design.components.InlineErrorState
import me.onvo.design.components.NoteTone
import me.onvo.design.components.SkeletonList
import me.onvo.design.components.SkeletonRow
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GameRef
import me.onvo.domain.rooms.AttachResult
import me.onvo.domain.rooms.InviteSource
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomInvite
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Sheet
import me.onvo.shared.cards.cardServices
import me.onvo.shared.cards.rooms.OpenRoomRow

/**
 * What the sender of an invitation can do: open a room for it, give it one that is already open,
 * or end it.
 *
 * @param ref the card as it is now.
 */
@Composable
fun ManageInviteSheet(
    ref: GameRef,
    title: String,
    source: InviteSource,
    onDismiss: () -> Unit,
) {
    val services = cardServices() ?: return
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val invite by remember(source) { services.invites.live(source) }.collectAsStateWithLifecycle(LoadState.Loading)
    val rooms by remember(ref.id) { services.rooms.live(ref.id) }.collectAsStateWithLifecycle(LoadState.Loading)
    var work by remember { mutableStateOf<ManageInviteState.Work?>(null) }
    var problem by remember { mutableStateOf<AttachResult?>(null) }
    var showsRooms by rememberSaveable { mutableStateOf(false) }

    fun ended(
        result: AttachResult,
        message: String,
    ) {
        work = null
        if (result == AttachResult.Done) {
            haptics.success()
            toasts.success(Strings.text(message))
            onDismiss()
        } else {
            haptics.failure()
            problem = result
            if (result == AttachResult.RoomClosed) scope.launch { services.rooms.refresh(ref.id) }
        }
    }

    val state = ManageInviteState(ref, title, source is InviteSource.Story, invite.value, rooms, work, problem, showsRooms)
    OnvoSheet(onDismiss, SheetStyle.Half, canDismiss = work == null) {
        ManageInviteContent(
            state,
            onStart = {
                // The errand has to know the room this device is in now, so it starts before the form.
                services.errands.begin(RoomErrand(RoomErrand.Purpose.Invite(source), ref.id))
                onDismiss()
                navigator.present(Sheet.CreateRoom(ref.id))
            },
            onToggleRooms = { showsRooms = !showsRooms },
            onAttach = { room ->
                if (room.id == state.current) {
                    onDismiss()
                } else {
                    work = ManageInviteState.Work.Attaching(room.id)
                    problem = null
                    scope.launch {
                        val done = if (state.isStory) "stories.invite.changed" else "invite.manage.attached"
                        ended(services.invites.attach(source, room.id), done)
                    }
                }
            },
            onCancelInvite = {
                work = ManageInviteState.Work.Cancelling
                problem = null
                scope.launch { ended(services.invites.cancel(source), "invite.manage.cancelled") }
            },
            onRetryRooms = { scope.launch { services.rooms.refresh(ref.id) } },
        )
    }
}

@Immutable
internal data class ManageInviteState(
    val ref: GameRef,
    val title: String,
    val isStory: Boolean,
    val invite: RoomInvite?,
    val rooms: LoadState<List<Room>>,
    val work: Work? = null,
    val problem: AttachResult? = null,
    val showsRooms: Boolean = false,
) {
    sealed interface Work {
        data class Attaching(
            val room: String,
        ) : Work

        data object Cancelling : Work
    }

    val current: String? get() = invite?.roomId

    /** The room that was given to the invitation is over, so nobody can join. */
    val hasLostRoom: Boolean
        get() = ref.room != null && current == null && rooms.value?.none { it.id == ref.room } == true

    /** Rooms that people can enter. The one on the invitation comes first, even when it filled up. */
    val choices: List<Room>
        get() =
            rooms.value
                .orEmpty()
                .filter { it.id == current || it.hasOpenSeat }
                .sortedBy { it.id != current }
}

@Composable
internal fun ManageInviteContent(
    state: ManageInviteState,
    onStart: () -> Unit,
    onToggleRooms: () -> Unit,
    onAttach: (Room) -> Unit,
    onCancelInvite: () -> Unit,
    onRetryRooms: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isBusy = state.work != null
    var asks by rememberSaveable { mutableStateOf(false) }
    Column(modifier) {
        SheetHeader(state.title, subtitle = InviteWords.interest(state.invite?.count ?: 0))
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = OnvoSpacing.page).padding(bottom = OnvoSpacing.xl),
            Arrangement.spacedBy(OnvoSpacing.xl),
        ) {
            Introduction(state)
            // After a new release of the game no room can go onto this invitation.
            if (state.problem != AttachResult.Outdated) {
                Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
                    OnvoButton(
                        tr("invite.manage.start"),
                        onStart,
                        icon = OnvoIcon.Plus,
                        size = ButtonSize.Large,
                        fullWidth = true,
                        enabled = !isBusy,
                    )
                    OnvoButton(
                        tr(if (state.current == null) "invite.manage.choose" else "invite.manage.replace"),
                        onToggleRooms,
                        Modifier.semantics { selected = state.showsRooms },
                        icon = OnvoIcon.Door,
                        kind = ButtonKind.Secondary,
                        fullWidth = true,
                        enabled = !isBusy,
                    )
                    AnimatedVisibility(
                        state.showsRooms,
                        enter = OnvoTheme.motion.unfold,
                        exit = OnvoTheme.motion.fold,
                    ) { OpenRooms(state, onAttach, onRetryRooms) }
                }
            }
            OnvoButton(
                tr("invite.manage.cancel"),
                { asks = true },
                kind = ButtonKind.Destructive,
                fullWidth = true,
                isLoading = state.work == ManageInviteState.Work.Cancelling,
                enabled = !isBusy,
            )
        }
    }
    if (asks) {
        ConfirmDialog(
            title = tr("invite.manage.cancel.ask"),
            message = tr(if (state.isStory) "stories.invite.cancelBody" else "invite.manage.cancel.body"),
            confirmTitle = tr("invite.manage.cancel"),
            onConfirm = {
                asks = false
                onCancelInvite()
            },
            onDismiss = { asks = false },
            isDestructive = true,
            cancelTitle = tr("invite.manage.keep"),
        )
    }
}

@Composable
private fun Introduction(state: ManageInviteState) {
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
        Text(tr("invite.manage.body"), style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary)
        val problem =
            when (state.problem) {
                AttachResult.RoomClosed -> "stories.invite.roomClosed"
                AttachResult.Outdated -> "invite.manage.release"
                AttachResult.Failed -> "invite.manage.failed"
                AttachResult.Done, null -> null
            }
        when {
            problem != null -> InfoNote(tr(problem), icon = OnvoIcon.Alert, tone = NoteTone.Danger)
            state.hasLostRoom && state.isStory ->
                InfoNote(tr("stories.invite.roomEnded"), icon = OnvoIcon.Clock, tone = NoteTone.Warning)
            state.current == null && state.ref.room == null -> {
                val isLonely = state.isStory && state.invite?.count == 0
                InfoNote(tr(if (isLonely) "stories.invite.nobodyYet" else "invite.manage.notify"), icon = OnvoIcon.Bell)
            }
        }
    }
}

@Composable
private fun OpenRooms(
    state: ManageInviteState,
    onAttach: (Room) -> Unit,
    onRetry: () -> Unit,
) {
    when (val rooms = state.rooms) {
        LoadState.Idle, LoadState.Loading -> SkeletonList(3) { SkeletonRow(avatar = 0.dp, margin = 0.dp) }
        is LoadState.Failed -> InlineErrorState(rooms.problem, onRetry)
        is LoadState.Loaded -> {
            val choices = state.choices
            if (choices.isEmpty()) {
                Text(
                    tr("invite.manage.none"),
                    Modifier.fillMaxWidth().padding(vertical = OnvoSpacing.lg),
                    style = OnvoTheme.type.callout,
                    color = OnvoTheme.colors.textSecondary,
                    textAlign = TextAlign.Center,
                )
            } else {
                GroupedSection(footer = if (state.isStory) tr("stories.invite.publicOnly") else null, isRaised = true) {
                    choices.forEach { room ->
                        OpenRoomRow(
                            room,
                            onClick = { onAttach(room) },
                            isCurrent = room.id == state.current,
                            isLoading = (state.work as? ManageInviteState.Work.Attaching)?.room == room.id,
                            enabled = state.work == null,
                        )
                    }
                }
            }
        }
    }
}
