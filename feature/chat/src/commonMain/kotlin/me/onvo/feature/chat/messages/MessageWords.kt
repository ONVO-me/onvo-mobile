package me.onvo.feature.chat.messages

import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.CustomAccessibilityAction
import me.onvo.core.format.OnvoFormat
import me.onvo.core.text.Strings
import me.onvo.design.text.formatTime
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.domain.chats.ChatEmoji
import me.onvo.domain.chats.ChatLine
import me.onvo.domain.chats.ChatText
import me.onvo.domain.chats.MessageAction
import me.onvo.domain.games.GameShareKind
import me.onvo.feature.chat.menu.title

/** A message as TalkBack reads it, in one go. */
@Composable
internal fun spokenMessage(
    row: ChatRow.Message,
    scene: ChatScene,
): String {
    val message = row.line.message
    val parts =
        buildList {
            add(if (row.line.isMine) tr("inbox.message.you") else row.author?.name ?: tr("inbox.someone"))
            if (message.isStoryReply) add(tr("inbox.message.story"))
            message.reply?.let { add(tr("inbox.reply") + ": " + it.preview()) }
            row.content.text?.let(::add)
            row.content.card?.let { add(listOfNotNull(it.kind.label(), it.title).joinToString(" ")) }
            if (message.image != null) add(tr("inbox.message.photo"))
            if (row.content.text == null && row.content.card == null && row.content.page == null && message.image == null) {
                add(tr("dm.attachment"))
            }
            add(formatTime(message.createdAt))
            if (message.editedAt != null) add(tr("inbox.message.edited"))
            row.line.delivery?.let { add(it.spoken(scene.isGroup)) }
            message.reactions.forEach { add("${it.emoji} ${it.count}") }
        }
    return parts.joinToString(", ")
}

@Composable
private fun ChatLine.Delivery.spoken(isGroup: Boolean): String = when (this) {
    ChatLine.Delivery.Sending -> tr("inbox.message.sending")
    ChatLine.Delivery.Waiting -> tr("inbox.message.waiting")
    is ChatLine.Delivery.Failed -> why.text(isGroup)
    ChatLine.Delivery.Sent -> tr("inbox.message.sent")
    ChatLine.Delivery.Read -> tr("inbox.message.read")
}

/** What a shared card is, in the words of the share sheet. */
@Composable
internal fun GameShareKind.label(): String = when (this) {
    GameShareKind.Game -> tr("invite.as.game")
    GameShareKind.Invite -> tr("invite.as.play")
    GameShareKind.Room -> tr("invite.as.room")
}

/** Swipes, long presses and links of a message, for people who can not see where they are. */
@Composable
internal fun spokenActions(
    row: ChatRow.Message,
    scene: ChatScene,
    handler: MessageHandler,
    actions: List<MessageAction>,
    canReact: Boolean,
): List<CustomAccessibilityAction> {
    val language = LocalLanguage.current
    val message = row.line.message

    fun action(
        title: String,
        run: () -> Unit,
    ) = CustomAccessibilityAction(title) {
        run()
        true
    }
    return buildList {
        message.reply?.let { quote -> add(action(tr("inbox.message.showOriginal")) { handler.showQuoted(quote) }) }
        // The message is one element, so its links have to be here to be found.
        message.body?.takeIf { ChatText.isAddress(it, scene.site) }?.let { address ->
            add(action(tr("media.openLink", "site" to scene.site.substringAfter("://"))) { handler.openAddress(address) })
        }
        for (person in message.mentions) {
            if (person.id in scene.present) {
                val title = Strings.text("shell.viewProfile", language) + " " + OnvoFormat.leftToRight("@" + person.username)
                add(action(title) { handler.openPerson(person.username) })
            }
        }
        for (it in actions) add(action(it.title(row.author)) { handler.act(row.line, it) })
        if (canReact) {
            for (emoji in ChatEmoji.entries) {
                val word = tr(if (message.myReaction == emoji.text) "inbox.message.unreact" else "inbox.message.react")
                add(action("$word ${emoji.text}") { handler.react(row.line, emoji.text) })
            }
        }
    }
}
