package me.onvo.feature.player.room

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverAspect
import me.onvo.design.media.CoverImage
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.player.launch.WaitStatus
import me.onvo.feature.player.session.RoomEntryState
import me.onvo.feature.player.sheet.PanelPage
import me.onvo.feature.player.sheet.PanelPrompts
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerState
import me.onvo.feature.player.ui.PlayerText

private enum class RoomPage { Entry, Invite, Waiting, Lobby }

/** The room: the way in, the wait, or the room itself. */
@Composable
internal fun RoomTab(
    state: PlayerState,
    prompts: PanelPrompts,
    onIntent: (PlayerIntent) -> Unit,
) {
    val page =
        when {
            state.room != null -> RoomPage.Lobby
            state.session.entry.isBusy -> RoomPage.Waiting
            state.form.invite != null -> RoomPage.Invite
            else -> RoomPage.Entry
        }
    val swap = OnvoTheme.motion.swap()
    Column(Modifier.fillMaxWidth()) {
        AnimatedContent(page, Modifier.weight(1f).fillMaxWidth(), { swap }, label = "room") { shown ->
            when (shown) {
                RoomPage.Lobby -> state.room?.let { RoomLobby(state, it, prompts, onIntent) }
                RoomPage.Waiting -> PanelPage { WaitingCard(state, onIntent) }
                RoomPage.Invite -> state.form.invite?.let { PanelPage { InviteCard(state, it, onIntent) } }
                RoomPage.Entry -> PanelPage { RoomEntry(state, onIntent) }
            }
        }
        if (page == RoomPage.Entry && state.session.hasAccount) CreateRoomBar(state, onIntent)
    }
}

/**
 * The way into a new room. It stays in sight at the bottom of the sheet, because the form is
 * longer than the sheet and most people change nothing in it.
 */
@Composable
private fun CreateRoomBar(
    state: PlayerState,
    onIntent: (PlayerIntent) -> Unit,
) = Column(
    Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
    Arrangement.spacedBy(OnvoSpacing.sm),
) {
    EntryError(state, onIntent)
    OnvoButton(tr("player.entry.create"), {
        onIntent(PlayerIntent.CreateRoom)
    }, icon = OnvoIcon.Plus, size = ButtonSize.Large, fullWidth = true)
}

/**
 * Replaces the form while the room is made or decides: the game in a lemon ring that turns,
 * what happens in large words, and a quiet way out. Closing the sheet does not cancel anything.
 */
@Composable
private fun WaitingCard(
    state: PlayerState,
    onIntent: (PlayerIntent) -> Unit,
) {
    val entry = state.session.entry
    val colors = OnvoTheme.colors
    val reduceMotion = LocalReduceMotion.current
    val turn =
        if (reduceMotion) {
            0f
        } else {
            rememberInfiniteTransition(label = "waitingRing")
                .animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "angle")
                .value
        }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = OnvoSpacing.xl, vertical = OnvoSpacing.xxl),
        Arrangement.spacedBy(OnvoSpacing.xl),
        Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(110.dp).clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = Stroke(4.dp.toPx(), cap = StrokeCap.Round)
                val inset = 2.dp.toPx()
                val box = Size(size.width - inset * 2, size.height - inset * 2)
                val topLeft = Offset(inset, inset)
                drawArc(colors.fill, 0f, 360f, false, topLeft, box, style = stroke)
                if (reduceMotion) {
                    drawArc(OnvoColors.Lemon.copy(alpha = 0.6f), -90f, 360f, false, topLeft, box, style = stroke)
                } else {
                    drawArc(OnvoColors.Lemon, turn - 90f, 100f, false, topLeft, box, style = stroke)
                }
            }
            CoverImage(
                url = state.game?.cover,
                title = state.title,
                modifier = Modifier.size(92.dp).clip(CircleShape),
                aspect = CoverAspect.Square,
                radius = 46.dp,
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        ) {
            if (entry is RoomEntryState.Waiting) {
                WaitStatus(entry)
            } else {
                Text(
                    PlayerText.wait(entry).first,
                    color = colors.text,
                    style = OnvoTheme.type.title2,
                    textAlign = TextAlign.Center,
                )
            }
            Text(
                tr("player.wait.keepPlaying"),
                color = colors.textSecondary,
                style = OnvoTheme.type.callout,
                textAlign = TextAlign.Center,
            )
        }
        OnvoButton(tr("player.wait.cancel"), { onIntent(PlayerIntent.CancelEntry) }, kind = ButtonKind.Plain)
    }
}
