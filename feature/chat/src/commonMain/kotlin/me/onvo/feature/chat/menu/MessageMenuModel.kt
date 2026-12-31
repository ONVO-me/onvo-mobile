package me.onvo.feature.chat.menu

import androidx.compose.runtime.Composable
import me.onvo.design.controls.MenuEntry
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.domain.chats.MessageAction
import me.onvo.domain.people.Author

/** @param author whoever wrote the message. */
@Composable
internal fun MessageAction.title(author: Author?): String = when (this) {
    MessageAction.View -> tr("page.open")
    MessageAction.Reply -> tr("inbox.reply")
    MessageAction.CreateRoom -> tr("invite.chat.createRoom")
    MessageAction.Copy -> tr("inbox.message.copy")
    MessageAction.Edit -> tr("inbox.message.edit")
    MessageAction.Report -> tr("inbox.message.reportPerson", "username" to (author?.username ?: tr("inbox.someone")))
    MessageAction.Unsend -> tr("sent.unsend")
    MessageAction.Retry -> tr("dm.retry")
    MessageAction.Discard -> tr("inbox.message.discard")
}

internal val MessageAction.icon: OnvoIcon
    get() =
        when (this) {
            MessageAction.View -> OnvoIcon.Eye
            MessageAction.Reply -> OnvoIcon.Reply
            MessageAction.CreateRoom -> OnvoIcon.Door
            MessageAction.Copy -> OnvoIcon.Copy
            MessageAction.Edit -> OnvoIcon.Pencil
            MessageAction.Report -> OnvoIcon.Flag
            MessageAction.Unsend, MessageAction.Discard -> OnvoIcon.Trash
            MessageAction.Retry -> OnvoIcon.Refresh
        }

@Composable
internal fun messageMenu(
    actions: List<MessageAction>,
    author: Author?,
    onPick: (MessageAction) -> Unit,
    extra: List<MenuEntry> = emptyList(),
): List<MenuEntry> {
    val entries =
        actions.map { action ->
            val isDestructive = action == MessageAction.Unsend || action == MessageAction.Discard
            MenuEntry(
                title = action.title(author),
                icon = action.icon,
                isDestructive = isDestructive,
                startsSection = isDestructive || action == MessageAction.Report,
                onClick = { onPick(action) },
            )
        }
    // What came from the system stands before the dangerous part.
    val split = entries.indexOfFirst { it.startsSection }.let { if (it < 0) entries.size else it }
    return entries.take(split) + extra + entries.drop(split)
}
