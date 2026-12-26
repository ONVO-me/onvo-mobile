package me.onvo.feature.player.sheet

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoDialog
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetStyle
import me.onvo.design.controls.SystemBack
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.player.session.PlayerPanel
import me.onvo.feature.player.ui.PlayerGeometry
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerState

/**
 * What is open above the game. One surface for everything, so that changing from the room to the
 * chat or a player does not close and open a sheet.
 *
 * The side panel stands beside a game in front. Above a minimized one there is only the sheet.
 */
@Composable
internal fun PlayerPanels(
    state: PlayerState,
    geometry: PlayerGeometry,
    isFullScreen: Boolean,
    onIntent: (PlayerIntent) -> Unit,
) {
    val panel = state.panel
    val isBeside = isFullScreen && geometry.usesSidePanel && panel != PlayerPanel.Invite
    val close = { onIntent(PlayerIntent.Show(null)) }
    if (panel != null && !isBeside) {
        // Every sheet starts low, so that the game stays visible.
        OnvoSheet(close, SheetStyle.Half) { PanelContent(state, panel, isShort = geometry.isShort, close, onIntent) }
    }
    if (isFullScreen && geometry.usesSidePanel) SidePanel(state, panel.takeIf { isBeside }, geometry, close, onIntent)
    if (state.chrome.isAskingToClose) CloseDialog(state, onIntent)
}

@Composable
private fun SidePanel(
    state: PlayerState,
    panel: PlayerPanel?,
    geometry: PlayerGeometry,
    close: () -> Unit,
    onIntent: (PlayerIntent) -> Unit,
) {
    // Stays in the panel while it moves away.
    var last by remember { mutableStateOf(panel) }
    SideEffect { if (panel != null) last = panel }
    val motion = OnvoTheme.motion
    val outwards = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val title = state.title
    AnimatedVisibility(panel != null, enter = fadeIn(motion.fade()), exit = fadeOut(motion.fade())) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.18f)).pointerInput(Unit) { detectTapGestures { close() } })
    }
    AnimatedVisibility(
        panel != null,
        enter = fadeIn(motion.layout()) + if (motion.isReduced) fadeIn() else slideInHorizontally(motion.layout()) { it * outwards },
        exit = fadeOut(motion.layout()) + if (motion.isReduced) fadeOut() else slideOutHorizontally(motion.layout()) { it * outwards },
    ) {
        val shown = panel ?: last ?: return@AnimatedVisibility
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        SystemBack(true, {}, {}, close)
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(OnvoSpacing.md), Alignment.CenterEnd) {
            Column(
                Modifier
                    .widthIn(max = MAX_WIDTH.dp)
                    .heightIn(max = MAX_HEIGHT.dp)
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .clip(OnvoShape.card)
                    .background(OnvoTheme.colors.sheet.copy(alpha = 0.97f))
                    .pointerInput(Unit) {}
                    .focusRequester(focus)
                    .focusTarget()
                    .onPreviewKeyEvent {
                        val isEscape = it.key == Key.Escape
                        if (isEscape && it.type == KeyEventType.KeyUp) close()
                        isEscape
                    }.semantics {
                        paneTitle = title
                        isTraversalGroup = true
                        dismiss {
                            close()
                            true
                        }
                    },
            ) { PanelContent(state, shown, isShort = geometry.isShort, close, onIntent) }
        }
    }
}

private const val MAX_WIDTH = 402
private const val MAX_HEIGHT = 716

/** What the sheet or the side panel shows. */
@Composable
private fun PanelContent(
    state: PlayerState,
    panel: PlayerPanel,
    isShort: Boolean,
    close: () -> Unit,
    onIntent: (PlayerIntent) -> Unit,
) {
    val prompts = remember { PanelPrompts() }
    // A page inside the sheet leads back to the one before, and only then to the game.
    SystemBack(state.chrome.back != null || state.chrome.isOpenedByBack, {}, {}) { onIntent(PlayerIntent.Back) }
    Box(Modifier.fillMaxWidth()) {
        when (panel) {
            PlayerPanel.Room, PlayerPanel.Chat, PlayerPanel.Settings -> PlayerTabs(state, panel, isShort, prompts, close, onIntent)
            is PlayerPanel.Profile -> key(panel.seat) { SeatProfileCard(state, panel.seat, prompts, close, onIntent) }
            PlayerPanel.Invite -> InvitePanel(state, close, onIntent)
            PlayerPanel.Plus -> PlusVoice(state, close, onIntent)
        }
    }
    PanelPromptHost(prompts, state, onIntent)
}

/** Closing gives up the seat, and a host may leave the others without a room. */
@Composable
private fun CloseDialog(
    state: PlayerState,
    onIntent: (PlayerIntent) -> Unit,
) {
    val room = state.room ?: return
    val leavesOthersBehind = room.isHost && room.connectedPlayers > 1
    val title = tr("player.exit.title")
    val cancel = { onIntent(PlayerIntent.KeepPlaying) }
    OnvoDialog(cancel, title) {
        Text(title, Modifier.semantics { heading() }, style = OnvoTheme.type.title2, color = OnvoTheme.colors.text)
        Text(
            tr(if (leavesOthersBehind) "player.exit.hostHint" else "player.exit.stayHint"),
            style = OnvoTheme.type.callout,
            color = OnvoTheme.colors.textSecondary,
        )
        Column(Modifier.padding(top = OnvoSpacing.sm), Arrangement.spacedBy(OnvoSpacing.sm)) {
            OnvoButton(tr("player.exit.stay"), {
                cancel()
                onIntent(PlayerIntent.Minimize)
            }, fullWidth = true)
            OnvoButton(tr("player.room.leave"), { onIntent(PlayerIntent.LeaveAndClose) }, kind = ButtonKind.Secondary, fullWidth = true)
            if (room.isHost) {
                OnvoButton(tr("player.room.end"), { onIntent(PlayerIntent.EndAndClose) }, kind = ButtonKind.Destructive, fullWidth = true)
            }
            OnvoButton(tr("common.cancel"), cancel, kind = ButtonKind.Plain, fullWidth = true)
        }
    }
}
