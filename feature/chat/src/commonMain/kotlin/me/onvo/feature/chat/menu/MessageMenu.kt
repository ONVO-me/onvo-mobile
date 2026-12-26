package me.onvo.feature.chat.menu

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import me.onvo.design.controls.LiftState
import me.onvo.design.controls.LiftedMenu
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.pressable
import me.onvo.design.glass.glass
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.ChatEmoji
import me.onvo.domain.chats.MessageAction
import me.onvo.feature.chat.messages.ChatRow
import me.onvo.feature.chat.messages.ChatScene
import me.onvo.feature.chat.messages.MessageHandler

/** The menu of a held message, with the reactions above it. */
@Composable
internal fun MessageMenu(
    lift: LiftState,
    row: ChatRow.Message,
    scene: ChatScene,
    canPlay: Boolean,
    handler: MessageHandler,
    onShare: (ChatRow.Message) -> Unit,
    onDismiss: () -> Unit,
) {
    val line = row.line
    val actions = MessageAction.menu(line, scene.isOpen, scene.isGroup, canPlay)
    val share = MenuEntry(tr("chat.share"), OnvoIcon.Share, onClick = { onShare(row) })
    val hasShare = line.isSettled && (row.content.text != null || row.content.card != null)
    LiftedMenu(
        state = lift,
        items = messageMenu(actions, row.author, { handler.act(line, it) }, listOf(share).filter { hasShare }),
        onDismiss = onDismiss,
        alignsEnd = line.isMine,
        accessory =
            if (MessageAction.canReact(line, scene.isOpen)) {
                {
                    ReactionBar(line.message.myReaction) { emoji ->
                        onDismiss()
                        handler.react(line, emoji)
                    }
                }
            } else {
                null
            },
    )
}

/** The six reactions of ONVO. They come up one after the other. */
@Composable
private fun ReactionBar(
    mine: String?,
    onPick: (String) -> Unit,
) {
    val reduceMotion = LocalReduceMotion.current
    Row(Modifier.glass(shape = OnvoShape.pill).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        for ((index, emoji) in ChatEmoji.entries.withIndex()) {
            val shown = remember { Animatable(if (reduceMotion) 1f else 0f) }
            LaunchedEffect(Unit) {
                delay(index * 22L)
                shown.animateTo(1f, OnvoMotion.pop())
            }
            val isMine = emoji.text == mine
            val hint = tr(if (isMine) "inbox.message.unreact" else "inbox.message.react")
            Box(
                Modifier
                    .size(46.dp)
                    .pressable(onClick = { onPick(emoji.text) }, label = hint, scale = 1.25f, shape = CircleShape)
                    .semantics {
                        contentDescription = emoji.text
                        selected = isMine
                    }.background(if (isMine) OnvoTheme.colors.accentSoft else Color.Transparent, CircleShape)
                    .graphicsLayer {
                        scaleX = shown.value
                        scaleY = shown.value
                    },
                contentAlignment = Alignment.Center,
            ) { Text(emoji.text, style = OnvoTheme.type.title2) }
        }
    }
}
