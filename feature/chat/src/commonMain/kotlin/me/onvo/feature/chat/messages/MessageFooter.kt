package me.onvo.feature.chat.messages

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import me.onvo.core.format.OnvoFormat
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.motion.AnimatedCount
import me.onvo.design.motion.pop
import me.onvo.design.text.formatTime
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.ChatLine
import me.onvo.domain.chats.ChatReaction
import me.onvo.domain.chats.OutboxMessage

/** Edited, the time, and what became of an own message. Only a failure is something to tap. */
@Composable
internal fun MessageFooter(
    line: ChatLine,
    isGroup: Boolean,
    onFailure: (OutboxMessage.Failure) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    val delivery = line.delivery
    if (delivery is ChatLine.Delivery.Failed) {
        Row(
            modifier
                .pressable(onClick = { onFailure(delivery.why) })
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(OnvoIcon.Alert, null, size = 15.dp, tint = colors.danger)
            Text(delivery.why.text(isGroup), style = OnvoTheme.type.caption, color = colors.danger, textAlign = TextAlign.End)
        }
        return
    }
    Row(
        // The message itself says all of this to TalkBack.
        modifier.clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val color = if (delivery == ChatLine.Delivery.Read) colors.textSecondary else colors.textTertiary
        val words =
            listOfNotNull(
                tr("inbox.message.edited").takeIf { line.message.editedAt != null },
                formatTime(line.message.createdAt).takeIf { line.showsTime },
                tr("inbox.message.waiting").takeIf { delivery == ChatLine.Delivery.Waiting },
            )
        if (words.isNotEmpty()) Text(words.joinToString(" · "), style = OnvoTheme.type.caption, color = color, maxLines = 1)
        AnimatedContent(
            targetState = delivery?.mark,
            transitionSpec = { (scaleIn(OnvoMotion.pop(), 0.6f) + fadeIn(OnvoMotion.fade())) togetherWith fadeOut(OnvoMotion.fade()) },
            label = "delivery",
        ) { mark ->
            if (mark == null) Spacer(Modifier.size(0.dp)) else Icon(mark, null, size = 15.dp, tint = color)
        }
    }
}

private val ChatLine.Delivery.mark: OnvoIcon?
    get() =
        when (this) {
            ChatLine.Delivery.Sending, ChatLine.Delivery.Waiting -> OnvoIcon.Clock
            ChatLine.Delivery.Sent -> OnvoIcon.Check
            ChatLine.Delivery.Read -> OnvoIcon.CheckDouble
            is ChatLine.Delivery.Failed -> null
        }

@Composable
internal fun OutboxMessage.Failure.text(isGroup: Boolean): String = when (this) {
    OutboxMessage.Failure.NotAllowed -> tr(if (isGroup) "inbox.chat.noRecipients" else "inbox.message.notSent")
    OutboxMessage.Failure.Rejected -> tr("inbox.chat.rejected")
    OutboxMessage.Failure.ReplyGone -> tr("inbox.chat.replyGone")
    OutboxMessage.Failure.RoomClosed -> tr("rooms.state.gone")
    OutboxMessage.Failure.Other -> tr("inbox.message.failed")
}

/** Emoji that people put on a message. A tap adds the own one, or takes it back. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MessageReactions(
    reactions: ImmutableList<ChatReaction>,
    isEnabled: Boolean,
    onTap: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (reaction in reactions) {
            key(reaction.emoji) {
                val hint = tr(if (reaction.mine) "inbox.message.unreact" else "inbox.message.react")
                val spoken = "${reaction.emoji} ${reaction.count}"
                Row(
                    Modifier
                        .pop(reaction.mine)
                        .pressable(
                            onClick = { onTap(reaction.emoji) },
                            label = hint,
                            enabled = isEnabled,
                            scale = 0.92f,
                            shape = OnvoShape.pill,
                        ).semantics(mergeDescendants = true) {
                            contentDescription = spoken
                            selected = reaction.mine
                        }.background(if (reaction.mine) colors.accentSoft else colors.fill, OnvoShape.pill)
                        .then(if (reaction.mine) Modifier.border(1.dp, colors.ring, OnvoShape.pill) else Modifier)
                        .heightIn(min = 28.dp)
                        .padding(horizontal = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(reaction.emoji, style = OnvoTheme.type.meta)
                    AnimatedCount(
                        count = reaction.count,
                        style = OnvoTheme.type.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.text,
                        text = OnvoFormat::compact,
                    )
                }
            }
        }
    }
}
