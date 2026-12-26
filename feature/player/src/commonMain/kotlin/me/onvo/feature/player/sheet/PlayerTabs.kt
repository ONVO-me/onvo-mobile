package me.onvo.feature.player.sheet

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
import me.onvo.design.components.Choice
import me.onvo.design.components.InfoNote
import me.onvo.design.components.NoteTone
import me.onvo.design.components.SegmentedPills
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.pressable
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverBackdrop
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.player.chat.RoomChatPage
import me.onvo.feature.player.controls.PlayerThumbnail
import me.onvo.feature.player.room.RoomTab
import me.onvo.feature.player.session.PlayerPanel
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerState
import me.onvo.feature.player.ui.PlayerText
import me.onvo.play.contract.RoomSnapshot

/** Room, chat and settings under one header. */
@Composable
internal fun PlayerTabs(
    state: PlayerState,
    tab: PlayerPanel,
    isShort: Boolean,
    prompts: PanelPrompts,
    close: () -> Unit,
    onIntent: (PlayerIntent) -> Unit,
) {
    // On a phone in landscape the keyboard leaves room for the text and little else.
    val isWriting = isShort && WindowInsets.ime.getBottom(LocalDensity.current) > 0
    if (!isShort) SheetArt(state)
    Column(Modifier.fillMaxWidth()) {
        if (!isWriting) {
            SheetHeader(
                state.title,
                subtitle = presence(state),
                onClose = close,
                leading = { PlayerThumbnail(state.game, state.title, size = 44.dp) },
            )
            if (state.isOnline) {
                SegmentedPills(
                    tab,
                    persistentListOf(
                        Choice(PlayerPanel.Room, tr("player.tab.room"), count = state.requests),
                        Choice(PlayerPanel.Chat, tr("player.tab.chat"), count = if (tab == PlayerPanel.Chat) 0 else state.chat.unread),
                        Choice(PlayerPanel.Settings, tr("player.tab.settings")),
                    ),
                    { onIntent(PlayerIntent.Show(it)) },
                    Modifier.padding(horizontal = OnvoSpacing.page).padding(bottom = OnvoSpacing.sm),
                    fullWidth = true,
                )
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                PlayerPanel.Chat -> RoomChatPage(state, prompts, onIntent)
                PlayerPanel.Settings -> GameSettingsPage(state, prompts, onIntent)
                else -> RoomTab(state, prompts, onIntent)
            }
        }
        CommandError(state, onIntent)
    }
}

/** The colors of the game fall onto the sheet, so that it belongs to this game. */
@Composable
private fun SheetArt(state: PlayerState) = CoverBackdrop(
    state.backdrop,
    state.title,
    Modifier
        .fillMaxWidth()
        .height(170.dp)
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent)), blendMode = BlendMode.DstIn)
        },
)

@Composable
private fun presence(state: PlayerState): String? {
    if (!state.isOnline) return null
    return when (state.room?.status) {
        null -> PlayerText.line(tr("player.presence.solo"), state.activity)
        RoomSnapshot.Status.Reconnecting -> tr("player.presence.reconnecting")
        else -> tr("player.presence.connected")
    }
}

/**
 * Says at the lower edge why a command failed. The switch or button that sent it can be anywhere
 * on a long page, and a message at the top would be out of sight.
 */
@Composable
internal fun ColumnScope.CommandError(
    state: PlayerState,
    onIntent: (PlayerIntent) -> Unit,
) {
    val error = state.control.error
    var last by remember { mutableStateOf(error) }
    SideEffect { if (error != null) last = error }
    val motion = OnvoTheme.motion
    AnimatedVisibility(
        error != null,
        enter = fadeIn(motion.control()) + expandVertically(motion.control()),
        exit = fadeOut(motion.control()) + shrinkVertically(motion.control()),
    ) {
        InfoNote(
            error ?: last.orEmpty(),
            Modifier
                .padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.sm)
                .pressable({ onIntent(PlayerIntent.ClearError) }, tr("common.close"), shape = OnvoShape.xl)
                .background(OnvoTheme.colors.sheet, OnvoShape.xl)
                .semantics { liveRegion = LiveRegionMode.Assertive },
            OnvoIcon.Alert,
            NoteTone.Danger,
        )
    }
}
