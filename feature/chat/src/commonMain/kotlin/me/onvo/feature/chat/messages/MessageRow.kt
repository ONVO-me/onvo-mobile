package me.onvo.feature.chat.messages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.LiftState
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.liftable
import me.onvo.design.controls.pressable
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.ChatEmoji
import me.onvo.domain.chats.ChatLine
import me.onvo.domain.chats.ChatQuote
import me.onvo.domain.chats.MessageAction
import me.onvo.domain.chats.OutboxMessage
import me.onvo.domain.people.Author
import me.onvo.feature.chat.ChatLayout
import me.onvo.shared.cards.invite.GameShareCard
import me.onvo.shared.cards.invite.ShareCardSize
import me.onvo.shared.people.AuthorAvatar
import me.onvo.shared.people.AuthorName
import me.onvo.shared.people.AuthorRing

/** What can happen to a message in the list. */
@Stable
internal interface MessageHandler : MessageLinks {
    fun act(
        line: ChatLine,
        action: MessageAction,
    )

    fun react(
        line: ChatLine,
        emoji: String,
    )

    fun showQuoted(quote: ChatQuote)

    /** A long press: the menu opens around the message, which stands at [bounds] on the screen. */
    fun lift(
        row: ChatRow.Message,
        bounds: Rect,
    )

    fun openStory(storyId: String)

    fun openImage(url: String)

    suspend fun loadLocalPicture(file: String): ByteArray?
}

/** One message with everything around it: the face beside, the reactions and the state below. */
@Composable
internal fun MessageRow(
    row: ChatRow.Message,
    scene: ChatScene,
    /** A room of the game of an invitation can be opened from here. */
    canPlay: Boolean,
    handler: MessageHandler,
    lift: LiftState,
    modifier: Modifier = Modifier,
) {
    val line = row.line
    if (line.message.removed) {
        RemovedMessage(line, modifier)
        return
    }
    val canReact = MessageAction.canReact(line, scene.isOpen)
    val actions = MessageAction.menu(line, scene.isOpen, scene.isGroup, canPlay)
    SwipeToReply(
        isEnabled = MessageAction.Reply in actions,
        onReply = { handler.act(line, MessageAction.Reply) },
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(
                start = if (line.isMine) freeSide(ChatLayout.face + OnvoSpacing.sm) else 0.dp,
                end = if (line.isMine) 0.dp else freeSide(0.dp),
            ),
            horizontalArrangement = if (line.isMine) Arrangement.End else Arrangement.Start,
        ) {
            if (!line.isMine) {
                Face(row.author.takeIf { line.startsRun }, handler)
                Spacer(Modifier.width(OnvoSpacing.sm))
            }
            Column(
                Modifier.weight(1f, fill = false).widthIn(max = ChatLayout.bubble),
                horizontalAlignment = if (line.isMine) Alignment.End else Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(ChatLayout.run),
            ) {
                if (scene.isGroup && !line.isMine && line.startsRun) SenderName(row.author, handler)
                MessageBody(row, scene, handler, actions, canReact, lift)
                if (line.message.reactions.isNotEmpty()) {
                    MessageReactions(line.message.reactions, canReact, { handler.react(line, it) })
                }
                if (line.showsTime || line.delivery != null) {
                    MessageFooter(line, scene.isGroup, { handler.failed(line, it) }, Modifier.padding(horizontal = OnvoSpacing.xs))
                }
            }
        }
    }
}

/** The bubble and the card of one message: what a long press lifts, and one stop for TalkBack. */
@Composable
private fun MessageBody(
    row: ChatRow.Message,
    scene: ChatScene,
    handler: MessageHandler,
    actions: List<MessageAction>,
    canReact: Boolean,
    lift: LiftState,
) {
    val line = row.line
    val card = row.content.card
    val spoken = spokenMessage(row, scene)
    val spokenActions = spokenActions(row, scene, handler, actions, canReact)
    Column(
        Modifier
            .messageGestures(
                onLongPress = { handler.lift(row, it) },
                onDoubleTap = {
                    // Twice more must not take the heart away again.
                    if (canReact && line.message.myReaction != ChatEmoji.Heart.text) handler.react(line, ChatEmoji.Heart.text)
                },
            ).liftable(lift, line.id),
        horizontalAlignment = if (line.isMine) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(ChatLayout.run),
    ) {
        val words =
            Modifier.clearAndSetSemantics {
                contentDescription = spoken
                customActions = spokenActions
            }
        line.message.story?.let { story ->
            StoryAnswerCard(story, line.isMine, handler::openStory)
        }
        line.message.image?.let { image ->
            ChatPicture(
                image = image,
                isMine = line.isMine,
                isStranger = scene.isRequest,
                isSending = line.delivery == ChatLine.Delivery.Sending,
                shape = line.bubbleShape(),
                loadLocalBytes = handler::loadLocalPicture,
                onOpen = handler::openImage,
            )
        }
        if (row.hasBubble) {
            MessageBubble(row, scene, handler, handler::showQuoted, words)
        } else {
            // A message that is only a card or photo still needs something that TalkBack can stop at.
            Box(words.size(1.dp))
        }
        if (card != null) GameShareCard(card, source = null, size = ShareCardSize.Bubble)
        row.content.page?.let { PageCard(it) }
        // The card plays alone. This is how somebody answers the invitation.
        if (MessageAction.CreateRoom in actions) {
            OnvoButton(
                title = tr("invite.chat.createRoom"),
                onClick = { handler.act(line, MessageAction.CreateRoom) },
                icon = OnvoIcon.Door,
                kind = ButtonKind.Secondary,
                size = ButtonSize.Small,
            )
        }
    }
}

@Composable
private fun Face(
    author: Author?,
    handler: MessageHandler,
) {
    if (author == null) {
        Spacer(Modifier.width(ChatLayout.face))
    } else {
        // The name in a group and the title of a direct chat lead to the same page.
        AuthorAvatar(
            author,
            Modifier.clearAndSetSemantics {},
            size = ChatLayout.face,
            ring = AuthorRing.None,
            onClick = { handler.openPerson(author.username) },
        )
    }
}

@Composable
private fun SenderName(
    author: Author?,
    handler: MessageHandler,
) {
    val style = OnvoTheme.type.caption.copy(fontWeight = FontWeight.SemiBold)
    val color = OnvoTheme.colors.textSecondary
    val padding = Modifier.padding(horizontal = OnvoSpacing.xs)
    if (author == null) {
        Text(tr("inbox.someone"), padding, style = style, color = color)
    } else {
        AuthorName(author, Modifier.pressable(onClick = { handler.openPerson(author.username) }).then(padding), style, color)
    }
}

@Composable
private fun RemovedMessage(
    line: ChatLine,
    modifier: Modifier,
) {
    Text(
        tr("inbox.row.deleted"),
        modifier
            .fillMaxWidth()
            .padding(vertical = OnvoSpacing.xs)
            .padding(start = if (line.isMine) 0.dp else ChatLayout.face + OnvoSpacing.sm)
            .wrapToSide(line.isMine),
        style = OnvoTheme.type.meta.copy(fontStyle = FontStyle.Italic),
        color = OnvoTheme.colors.textTertiary,
    )
}

/** Large text needs the whole width. */
@Composable
private fun freeSide(extra: Dp) = if (LocalDensity.current.fontScale > 1.5f) OnvoSpacing.sm else ChatLayout.free + extra

/** Sending the same again helps when something was wrong on the way, and not when it was the message. */
private fun MessageHandler.failed(
    line: ChatLine,
    failure: OutboxMessage.Failure,
) = act(
    line,
    when (failure) {
        OutboxMessage.Failure.Rejected, OutboxMessage.Failure.RoomClosed -> MessageAction.Edit
        else -> MessageAction.Retry
    },
)
