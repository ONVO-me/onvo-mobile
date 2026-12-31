package me.onvo.feature.chat.messages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.floor
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.ChatMessage
import me.onvo.domain.chats.ChatQuote
import me.onvo.domain.chats.ChatText
import me.onvo.feature.chat.themes.LocalChatLook

/** Where the links in a message lead. */
internal interface MessageLinks {
    fun openPerson(username: String)

    fun openAddress(url: String)
}

/** The words of a message, with people of the chat and ONVO addresses as links. */
@Composable
internal fun MessageText(
    text: String,
    message: ChatMessage,
    scene: ChatScene,
    isMine: Boolean,
    links: MessageLinks,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    val look = LocalChatLook.current
    val opened = rememberUpdatedState(links)
    val onMine = look?.onMine ?: colors.onAction
    val linkColor = if (isMine) onMine else look?.accent ?: colors.accent
    val words =
        remember(text, message.mentions, scene.present, scene.viewer, scene.site, linkColor) {
            linked(text, message, scene, linkColor, opened::value)
        }
    SnugText(
        text = words,
        style = OnvoTheme.type.callout.copy(textDirection = TextDirection.Content),
        color = if (isMine) onMine else look?.onTheirs ?: colors.text,
        modifier = modifier,
    )
}

private fun linked(
    text: String,
    message: ChatMessage,
    scene: ChatScene,
    color: Color,
    links: () -> MessageLinks,
): AnnotatedString {
    val underlined = TextLinkStyles(SpanStyle(color = color, textDecoration = TextDecoration.Underline))
    if (ChatText.isAddress(text, scene.site)) {
        return buildAnnotatedString {
            append(text)
            addLink(LinkAnnotation.Clickable("address", underlined) { links().openAddress(text) }, 0, text.length)
        }
    }
    val mentions = ChatText.mentions(text, message.mentions, scene.present)
    if (mentions.isEmpty()) return AnnotatedString(text)
    // The viewer's own name stands out, but there is no need to open it.
    val own = TextLinkStyles(SpanStyle(color = color, fontWeight = FontWeight.Bold))
    return buildAnnotatedString {
        append(text)
        for (mention in mentions) {
            val username = mention.person.username
            val style = if (mention.person.id == scene.viewer) own else underlined
            addLink(
                LinkAnnotation.Clickable("person", style) { links().openPerson(username) },
                mention.range.first,
                mention.range.last + 1,
            )
        }
    }
}

/** A text that is only as wide as its longest line. A plain one keeps the whole width once it wraps. */
@Composable
internal fun SnugText(
    text: AnnotatedString,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
) {
    val result = remember { arrayOfNulls<TextLayoutResult>(1) }
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { result[0] = it },
        modifier =
            modifier.layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val lines = result[0]?.takeIf { it.lineCount > 1 }
                if (lines == null) {
                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                } else {
                    val left = floor((0 until lines.lineCount).minOf(lines::getLineLeft)).toInt().coerceAtLeast(0)
                    val right = ceil((0 until lines.lineCount).maxOf(lines::getLineRight)).toInt().coerceAtMost(placeable.width)
                    val width = (right - left).coerceIn(constraints.minWidth, placeable.width)
                    layout(width, placeable.height) { placeable.place(-left, 0) }
                }
            },
    )
}

/** The message this one answers. */
@Composable
internal fun QuoteLine(
    quote: ChatQuote,
    name: String,
    isMine: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    val look = LocalChatLook.current
    val color = if (isMine) look?.onMineSecondary ?: colors.onActionSecondary else colors.textSecondary
    val onMine = look?.onMine ?: colors.onAction
    Row(modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.width(2.5.dp).fillMaxHeight().background(if (isMine) color else colors.ring, OnvoShape.pill))
        Column(Modifier.padding(vertical = 1.dp)) {
            Text(
                name,
                style = OnvoTheme.type.caption.copy(fontWeight = FontWeight.SemiBold, textDirection = TextDirection.Content),
                color = if (isMine) onMine else colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            SnugText(
                AnnotatedString(quote.preview()),
                OnvoTheme.type.meta.copy(textDirection = TextDirection.Content),
                color,
                maxLines = 2,
            )
        }
    }
}

@Composable
internal fun ChatQuote.preview(): String = body?.takeIf { it.isNotBlank() } ?: title ?: tr("dm.attachment")
