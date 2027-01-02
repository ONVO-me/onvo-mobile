package me.onvo.feature.chat.messages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.ChatLine
import me.onvo.domain.chats.ChatQuote
import me.onvo.domain.chats.ChatText
import me.onvo.feature.chat.themes.LocalChatLook

/** Nothing but emoji needs no ground, so it is drawn large and bare. */
internal val ChatRow.Message.isBare: Boolean
    get() =
        line.message.reply == null &&
            !line.message.isStoryReply &&
            line.message.image == null &&
            line.message.story == null &&
            content.text?.let(ChatText::isOnlyEmoji) == true

/** False for a message that is only a card, page or photo without words or quote. */
internal val ChatRow.Message.hasBubble: Boolean
    get() =
        content.text != null ||
            (content.card == null && content.page == null && line.message.image == null && line.message.story == null) ||
            line.message.reply != null ||
            (line.message.isStoryReply && line.message.story == null)

/** The words of a message on their colored ground. */
@Composable
internal fun MessageBubble(
    row: ChatRow.Message,
    scene: ChatScene,
    links: MessageLinks,
    onQuote: (ChatQuote) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    val look = LocalChatLook.current
    val message = row.line.message
    val isMine = row.line.isMine
    val text = row.content.text
    if (row.isBare && text != null) {
        Text(text, modifier, style = OnvoTheme.type.number)
        return
    }
    val quiet = if (isMine) look?.onMineSecondary ?: colors.onActionSecondary else colors.textSecondary
    val shape = row.line.bubbleShape()
    val bubbleModifier =
        when {
            isMine && look != null -> modifier.background(look.mineBrush, shape)
            isMine -> modifier.background(colors.action, shape)
            message.mentions.any { it.id == scene.viewer } -> modifier.background(colors.accentSoft, shape)
            else -> modifier.background(look?.theirs ?: colors.bubble, shape)
        }
    Column(
        bubbleModifier.padding(horizontal = 14.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (message.isStoryReply && message.story == null) {
            val label = message.storyLabel?.let { if (it == "photo") tr("inbox.message.photo") else it }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(OnvoIcon.Reply, null, size = 14.dp, tint = quiet)
                Text(
                    listOfNotNull(tr("inbox.message.story"), label).joinToString(" · "),
                    style = OnvoTheme.type.caption,
                    color = quiet,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        message.reply?.let { quote ->
            QuoteLine(
                quote,
                quote.authorName(scene.viewer),
                isMine,
                Modifier.pressable(onClick = { onQuote(quote) }, label = tr("inbox.message.showOriginal")),
            )
        }
        when {
            text != null -> MessageText(text, message, scene, isMine, links)
            // Something this app does not open. Its address is any text the sender chose, so nothing loads it.
            row.content.card == null && row.content.page == null && message.image == null ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(OnvoIcon.Attach, null, size = 18.dp, tint = quiet)
                    Text(tr("dm.attachment"), style = OnvoTheme.type.callout, color = quiet)
                }
        }
    }
}

/** The side of the writer gets a tight corner where two bubbles of a run touch. */
internal fun ChatLine.bubbleShape(): Shape {
    val round = OnvoRadius.bubble
    val top = if (startsRun) round else OnvoRadius.bubbleTail
    val bottom = if (endsRun) round else OnvoRadius.bubbleTail
    return if (isMine) RoundedCornerShape(round, top, bottom, round) else RoundedCornerShape(top, round, round, bottom)
}
