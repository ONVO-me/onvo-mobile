package me.onvo.feature.player.controls

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.CountBadge
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.motion.AnimatedCount
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.player.session.PlayerPanel
import me.onvo.feature.player.ui.MicState
import me.onvo.feature.player.ui.PlayerGeometry
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerState
import me.onvo.feature.player.ui.PlayerText

/** What a pull on the bar does. Distances are in dp, down is positive. */
@Immutable
internal class BarPull(
    val onDrag: (Float) -> Unit = {},
    /** The distance, and where the throw would end. */
    val onEnd: (Float, Float) -> Unit = { _, _ -> },
)

/**
 * The two groups of controls over the game, or the one round button they fold into. Everything
 * between them belongs to the game: no element here is larger than what it draws.
 */
@Composable
internal fun PlayerControls(
    state: PlayerState,
    geometry: PlayerGeometry,
    onIntent: (PlayerIntent) -> Unit,
    pull: BarPull,
    isQuiet: Boolean,
) {
    val isCollapsed = state.chrome.isCollapsed
    val motion = OnvoTheme.motion
    AnimatedVisibility(!isCollapsed && !isQuiet, enter = fadeIn(motion.fade()), exit = fadeOut(motion.fade())) {
        // Keeps white icons readable over a bright sky.
        Spacer(
            Modifier
                .fillMaxWidth()
                .height((geometry.rail + 24).dp)
                .background(TopScrimBrush),
        )
    }
    AnimatedVisibility(
        visible = !isCollapsed,
        enter = fadeIn(motion.control()) + slideInVertically(motion.control()) { -it },
        exit = fadeOut(motion.control()) + slideOutVertically(motion.control()) { -it },
    ) {
        Row(
            Modifier.placedIn(geometry.bar),
            Arrangement.spacedBy(6.dp),
            Alignment.CenterVertically,
        ) {
            GameGroup(state, geometry.isWide, isQuiet, pull, onIntent)
            Spacer(Modifier.weight(1f))
            if (state.isOnline) PeopleGroup(state, isQuiet, pull, onIntent)
        }
    }
    AnimatedVisibility(isCollapsed, enter = motion.appear, exit = motion.disappear) {
        CollapsedControls(state, geometry, isQuiet, onIntent)
    }
}

/**
 * Down puts the whole player away, a flick up folds the controls. Buttons keep their taps, and the
 * space between the groups stays with the game.
 */
@Composable
private fun Modifier.pullable(
    pull: BarPull,
    onIntent: (PlayerIntent) -> Unit,
): Modifier {
    val current by rememberUpdatedState(pull)
    val send by rememberUpdatedState(onIntent)
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            send(PlayerIntent.Wake)
            val velocity = VelocityTracker()
            velocity.addPosition(down.uptimeMillis, down.position)
            var distance = 0f
            val start =
                awaitTouchSlopOrCancellation(down.id) { change, over ->
                    change.consume()
                    distance = over.y / density
                } ?: return@awaitEachGesture
            var isFinished = false
            try {
                current.onDrag(distance)
                isFinished =
                    drag(start.id) { change ->
                        distance += change.positionChange().y / density
                        velocity.addPosition(change.uptimeMillis, change.position)
                        change.consume()
                        current.onDrag(distance)
                    }
            } finally {
                when {
                    // The system took the touch away, or another finger came.
                    !isFinished -> current.onEnd(0f, 0f)
                    distance < -20 -> {
                        current.onEnd(0f, 0f)
                        send(PlayerIntent.Collapse(true))
                    }
                    else -> current.onEnd(distance, distance + velocity.calculateVelocity().y / density * THROW_SECONDS)
                }
            }
        }
    }
}

/** How far a throw goes on by itself. */
internal const val THROW_SECONDS = 0.18f

/** Everything that ends or hides the game, for a long press on the way back. */
@Composable
internal fun playerMenu(
    state: PlayerState,
    onIntent: (PlayerIntent) -> Unit,
): List<MenuEntry> = buildList {
    val isCollapsed = state.chrome.isCollapsed
    add(MenuEntry(tr("player.bar.minimize"), OnvoIcon.ChevronDown) { onIntent(PlayerIntent.Minimize) })
    add(
        MenuEntry(
            tr(if (isCollapsed) "player.bar.expand" else "player.bar.collapse"),
            if (isCollapsed) OnvoIcon.Expand else OnvoIcon.Minimize,
        ) { onIntent(PlayerIntent.Collapse(!isCollapsed)) },
    )
    if (state.room != null) add(MenuEntry(tr("player.room.leave"), OnvoIcon.Door) { onIntent(PlayerIntent.LeaveRoom) })
    add(MenuEntry(tr("player.bar.close"), OnvoIcon.Close, isDestructive = true, startsSection = true) { onIntent(PlayerIntent.Close) })
}

/** Back to the app, and the game itself. */
@Composable
private fun GameGroup(
    state: PlayerState,
    isWide: Boolean,
    isQuiet: Boolean,
    pull: BarPull,
    onIntent: (PlayerIntent) -> Unit,
) {
    val opacity by animateFloatAsState(if (isQuiet) QUIET else 1f, OnvoTheme.motion.fade())
    var isMenuOpen by remember { mutableStateOf(false) }
    Box(Modifier.pullable(pull, onIntent)) {
        Row(Modifier.controlCapsule(if (isQuiet) QUIET else 1f).fadedTo { opacity }, verticalAlignment = Alignment.CenterVertically) {
            ControlButton(OnvoIcon.ChevronDown, tr("player.bar.minimize"), { onIntent(PlayerIntent.Minimize) })
            Row(
                Modifier
                    .height(OnvoSize.touch)
                    .pressable(
                        { onIntent(PlayerIntent.Toggle(PlayerPanel.Settings)) },
                        tr("player.bar.settings"),
                        shape = OnvoShape.pill,
                        onLongClick = { isMenuOpen = true },
                        longClickLabel = tr("player.bar.menu"),
                    ).semantics { contentDescription = state.title }
                    .padding(end = if (isWide) 14.dp else 6.dp),
                Arrangement.spacedBy(8.dp),
                Alignment.CenterVertically,
            ) {
                PlayerThumbnail(state.game, state.title, size = 34.dp)
                if (isWide) Label(state.title, Modifier.widthIn(max = 240.dp), color = Color.White)
            }
        }
        OnvoMenu(isMenuOpen, { isMenuOpen = false }, playerMenu(state, onIntent), header = state.title)
    }
}

/** People, chat, microphone and the invitation. */
@Composable
private fun PeopleGroup(
    state: PlayerState,
    isQuiet: Boolean,
    pull: BarPull,
    onIntent: (PlayerIntent) -> Unit,
) {
    val opacity by animateFloatAsState(if (isQuiet) QUIET else 1f, OnvoTheme.motion.fade())
    val quiet = Modifier.fadedTo { opacity }
    Row(Modifier.pullable(pull, onIntent).controlCapsule(if (isQuiet) QUIET else 1f), verticalAlignment = Alignment.CenterVertically) {
        PeopleButton(state, quiet, onIntent)
        val hasUnread = state.chat.unread > 0
        Box(quiet) {
            ControlButton(
                OnvoIcon.Chat,
                tr("player.bar.chat"),
                { onIntent(PlayerIntent.Toggle(PlayerPanel.Chat)) },
                isOn = state.panel == PlayerPanel.Chat,
                value = if (hasUnread) tr("player.a11y.unread") else null,
            )
            androidx.compose.animation.AnimatedVisibility(
                hasUnread,
                Modifier.align(Alignment.TopEnd).padding(8.dp),
                enter = OnvoTheme.motion.appear,
                exit = OnvoTheme.motion.disappear,
            ) { UnreadDot() }
        }
        MicButton(
            state.mic,
            onIntent,
            // While the player is heard, that stays clear.
            if (state.mic == MicState.Live) Modifier else quiet,
            isHeld = state.chrome.isPushToTalk,
        )
        val invite = tr("player.bar.inviteFriends")
        Box(
            quiet
                .size(OnvoSize.touch)
                .pressable({ onIntent(PlayerIntent.Invite) }, scale = 0.9f, shape = CircleShape)
                .semantics { contentDescription = invite },
            Alignment.Center,
        ) {
            Box(Modifier.size(38.dp).background(OnvoTheme.colors.action, CircleShape), Alignment.Center) {
                Icon(OnvoIcon.Plus, null, size = 21.dp, tint = OnvoTheme.colors.onAction)
            }
        }
    }
}

@Composable
private fun PeopleButton(
    state: PlayerState,
    modifier: Modifier,
    onIntent: (PlayerIntent) -> Unit,
) {
    val count = state.room?.connectedPlayers ?: 1
    val requests = state.requests
    val value =
        PlayerText.line(
            tr("player.a11y.people", "count" to count),
            if (requests > 0) tr("player.a11y.requests", "count" to requests) else null,
        )
    val label = tr("player.bar.people")
    Box(modifier) {
        Row(
            Modifier
                .height(OnvoSize.touch)
                .pressable({ onIntent(PlayerIntent.Toggle(PlayerPanel.Room)) }, shape = OnvoShape.pill)
                .semantics {
                    contentDescription = label
                    stateDescription = value
                }.padding(start = 14.dp, end = 8.dp),
            Arrangement.spacedBy(5.dp),
            Alignment.CenterVertically,
        ) {
            Icon(OnvoIcon.People, null, isSolid = state.panel == PlayerPanel.Room, size = 20.dp, tint = Color.White)
            AnimatedCount(count, color = Color.White)
        }
        if (requests > 0) CountBadge(requests, Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = 1.dp))
    }
}

private val TopScrimBrush = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.34f), Color.Transparent))
