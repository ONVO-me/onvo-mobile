package me.onvo.feature.player.dock

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import me.onvo.core.text.Strings
import me.onvo.design.controls.CountBadge
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.pressable
import me.onvo.design.glass.glass
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.play.PlayStage
import me.onvo.feature.player.controls.MicButton
import me.onvo.feature.player.controls.PlayerThumbnail
import me.onvo.feature.player.controls.UnreadDot
import me.onvo.feature.player.notices.CountdownText
import me.onvo.feature.player.notices.RestartCountdown
import me.onvo.feature.player.session.PlayPhase
import me.onvo.feature.player.session.PlayerPanel
import me.onvo.feature.player.session.PlayerWords
import me.onvo.feature.player.session.RoomEntryState
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerState
import me.onvo.feature.player.ui.PlayerText
import me.onvo.navigation.LocalPlayerOrigins
import me.onvo.play.contract.RoomWait

/** The second line of the capsule: the most urgent thing about a game nobody sees right now. */
internal sealed interface DockStatus {
    data class Restart(
        val at: Long,
    ) : DockStatus

    data class HostReturn(
        val isMine: Boolean,
        val deadline: Long,
    ) : DockStatus

    data class Waiting(
        val text: String,
        val expiresAt: Long?,
    ) : DockStatus

    /** @param isBad it needs the player. */
    data class Line(
        val text: String,
        val isBad: Boolean = false,
    ) : DockStatus

    companion object {
        private fun text(
            key: String,
            vararg values: Pair<String, Any?>,
        ) = Strings.text("player.$key", *values)

        fun of(state: PlayerState): DockStatus {
            val session = state.session
            val restart = session.release?.reloadAt
            val hostReturn = session.hostReturn
            val entry = session.entry
            val phase = session.phase
            val notice = session.notice
            val room = state.room
            val ending = session.ending?.takeUnless { it == state.chrome.dismissedEnding }
            return when {
                restart != null -> Restart(restart.toLong())
                hostReturn != null -> HostReturn(hostReturn.isMine, hostReturn.deadline)
                entry.isBusy -> {
                    val wait = (entry as? RoomEntryState.Waiting)?.wait
                    Waiting(PlayerText.wait(entry).first, (wait as? RoomWait.Approval)?.expiresAt)
                }
                phase is PlayPhase.Failed -> Line(Strings.text(PlayerWords.failure(phase.failure)), isBad = true)
                // It is there for seconds, and everything below comes back after it.
                notice != null -> Line(notice.text)
                room != null ->
                    Line(
                        PlayerText.line(text("dock.people", "count" to room.connectedPlayers), PlayerText.roomName(room.listing)),
                    )
                ending != null -> Line(Strings.text(PlayerWords.ending(ending.reason)))
                phase is PlayPhase.Preparing -> Line(text("load.opening"))
                else -> Line(text("dock.paused"))
            }
        }
    }
}

/**
 * The minimized game above the bottom bar. A tap or a pull upwards brings it back, and its cover is
 * the place the full screen grows out of.
 */
@Composable
internal fun NowPlayingCapsule(
    state: PlayerState?,
    onIntent: (PlayerIntent) -> Unit,
) {
    val isShown = state?.stage == PlayStage.Minimized
    // Stays in the capsule while it leaves.
    var last by remember { mutableStateOf(state) }
    SideEffect { if (state != null) last = state }
    AnimatedVisibility(isShown, enter = OnvoTheme.motion.rise, exit = OnvoTheme.motion.sink) {
        (state ?: last)?.let { Capsule(it, onIntent) }
    }
}

@Composable
private fun Capsule(
    state: PlayerState,
    onIntent: (PlayerIntent) -> Unit,
) {
    var isMenuOpen by remember { mutableStateOf(false) }
    val label = tr("player.dock.open")
    val unread = tr("player.a11y.unread")
    Box(Modifier.fillMaxWidth(), Alignment.Center) {
        Row(
            Modifier
                .pulledUp { onIntent(PlayerIntent.Expand) }
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .glass(shape = OnvoShape.xxl)
                .heightIn(min = 60.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .pressable(
                        { onIntent(PlayerIntent.Expand) },
                        label,
                        shape = OnvoShape.xxl,
                        onLongClick = { isMenuOpen = true },
                        longClickLabel = tr("player.bar.menu"),
                    ).semantics { if (state.chat.unread > 0) stateDescription = unread }
                    .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                Arrangement.spacedBy(12.dp),
                Alignment.CenterVertically,
            ) {
                DockCover(state)
                Column(Modifier.weight(1f)) {
                    Label(state.title, style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold), color = OnvoTheme.colors.text)
                    StatusLine(DockStatus.of(state))
                }
            }
            DockButtons(state, onIntent)
        }
        OnvoMenu(isMenuOpen, { isMenuOpen = false }, dockMenu(state, onIntent), header = state.title)
    }
}

@Composable
private fun DockCover(state: PlayerState) {
    val origins = LocalPlayerOrigins.current
    Box {
        PlayerThumbnail(
            state.game,
            state.title,
            Modifier.onGloballyPositioned { origins.capsule = it.boundsInWindow() },
            size = 44.dp,
        )
        if (state.requests > 0) {
            CountBadge(state.requests, Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-6).dp))
        } else if (state.chat.unread > 0) {
            UnreadDot(Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp))
        }
    }
}

@Composable
private fun StatusLine(status: DockStatus) {
    val style = OnvoTheme.type.meta.tabular()
    val color = OnvoTheme.colors.textSecondary
    when (status) {
        is DockStatus.Restart -> RestartCountdown(status.at, style, OnvoTheme.colors.accent)
        is DockStatus.HostReturn ->
            TimedLine(tr(if (status.isMine) "player.host.yours" else "player.host.away"), status.deadline)
        is DockStatus.Waiting -> TimedLine(status.text, status.expiresAt)
        is DockStatus.Line -> Label(status.text, style = style, color = if (status.isBad) OnvoTheme.colors.danger else color)
    }
}

@Composable
private fun TimedLine(
    text: String,
    deadline: Long?,
) = Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
    Label(text, Modifier.weight(1f, fill = false), OnvoTheme.type.meta, OnvoTheme.colors.accent)
    if (deadline != null) CountdownText(deadline)
}

/** The one thing that helps right now, then the microphone, then leaving. */
@Composable
private fun DockButtons(
    state: PlayerState,
    onIntent: (PlayerIntent) -> Unit,
) {
    val tint = OnvoTheme.colors.text
    if (state.room?.isAudible == true) MicButton(state.mic, onIntent, idleColor = tint, isHeld = state.chrome.isPushToTalk)
    val entry = state.session.entry
    when {
        entry.isBusy -> IconButton(OnvoIcon.Close, tr("player.wait.cancel"), { onIntent(PlayerIntent.CancelEntry) }, tint = tint)
        state.room != null ->
            IconButton(OnvoIcon.Door, tr("player.bar.close"), { onIntent(PlayerIntent.Close) }, tint = tint)
        else -> IconButton(OnvoIcon.Close, tr("player.bar.close"), { onIntent(PlayerIntent.Close) }, tint = tint)
    }
}

@Composable
private fun dockMenu(
    state: PlayerState,
    onIntent: (PlayerIntent) -> Unit,
): List<MenuEntry> {
    val open = MenuEntry(tr("player.dock.open"), OnvoIcon.Expand) { onIntent(PlayerIntent.Expand) }
    val room = MenuEntry(tr("player.bar.people"), OnvoIcon.People) { onIntent(PlayerIntent.Show(PlayerPanel.Room)) }
    val chat = MenuEntry(tr("player.bar.chat"), OnvoIcon.Chat) { onIntent(PlayerIntent.Show(PlayerPanel.Chat)) }
    val invite = MenuEntry(tr("player.bar.inviteFriends"), OnvoIcon.PersonPlus) { onIntent(PlayerIntent.Invite) }
    val leave = MenuEntry(tr("player.room.leave"), OnvoIcon.Door, startsSection = true) { onIntent(PlayerIntent.LeaveRoom) }
    val close =
        MenuEntry(tr("player.bar.close"), OnvoIcon.Close, isDestructive = true, startsSection = state.room == null) {
            onIntent(PlayerIntent.Close)
        }
    return buildList {
        add(open)
        if (state.isOnline) add(room)
        if (state.room != null) {
            add(chat)
            add(invite)
            add(leave)
        }
        add(close)
    }
}

/** Follows a pull upwards a little and opens the game when it was meant. */
@Composable
private fun Modifier.pulledUp(onPull: () -> Unit): Modifier {
    var pulled by remember { mutableFloatStateOf(0f) }
    val pull by rememberUpdatedState(onPull)
    return offset { IntOffset(0, (pulled * 0.35f).roundToInt()) }.pointerInput(Unit) {
        detectVerticalDragGestures(
            onDragEnd = {
                if (pulled < -PULL.dp.toPx()) pull()
                pulled = 0f
            },
            onDragCancel = { pulled = 0f },
        ) { change, amount ->
            change.consume()
            pulled = (pulled + amount).coerceAtMost(0f)
        }
    }
}

private const val PULL = 28
