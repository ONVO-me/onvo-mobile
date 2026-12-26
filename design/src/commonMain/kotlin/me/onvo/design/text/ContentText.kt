package me.onvo.design.text

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.core.format.ContentLink
import me.onvo.core.format.ContentLinks
import me.onvo.design.controls.pressable
import me.onvo.design.theme.OnvoTheme

/**
 * What somebody wrote, as they wrote it: a post, a comment, a message. Every paragraph follows its
 * own first letter and not the language of the app.
 *
 * People, tags and addresses become links when their handler is there, and stay plain text when it
 * is null. [onMention] gets the name in small letters without the @, [onLink] a full http or https
 * address, [onHashtag] the tag without the #. Addresses of ONVO games go to [onGame], or to
 * [onLink] when that is null. Check an address before opening it: this text comes from strangers.
 * [isMention] can limit the names to people who are known, such as the members of a group.
 *
 * With [maxLines] and [isExpandable] a longer text ends with "Show more". It opens in place, or
 * calls [onMore] when the rest is shown on another page. The line is part of the first layout, so
 * a list does not jump. Give the text `fillMaxWidth()` to let Arabic start at the right edge.
 */
@Composable
fun ContentText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = OnvoTheme.type.body,
    color: Color = OnvoTheme.colors.text,
    linkColor: Color = OnvoTheme.colors.accent,
    maxLines: Int = Int.MAX_VALUE,
    isExpandable: Boolean = false,
    isSelectable: Boolean = false,
    isMention: (String) -> Boolean = { true },
    onMention: ((String) -> Unit)? = null,
    onHashtag: ((String) -> Unit)? = null,
    onLink: ((String) -> Unit)? = null,
    onGame: ((game: String, url: String) -> Unit)? = null,
    onMore: (() -> Unit)? = null,
) {
    val words = rememberLinkedText(text, linkColor, isMention, onMention, onHashtag, onLink, onGame)
    val shown = style.copy(textDirection = TextDirection.Content)
    var isOpen by rememberSaveable(text) { mutableStateOf(false) }
    // Most texts are short, and those need no second look.
    val mayBeCut = isExpandable && maxLines != Int.MAX_VALUE && mayExceed(text, maxLines)
    val body = @Composable { place: Modifier, onLayout: (Boolean) -> Unit ->
        val content = @Composable {
            Text(
                words,
                place,
                style = shown,
                color = color,
                maxLines = if (isOpen) Int.MAX_VALUE else maxLines,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { onLayout(it.hasVisualOverflow) },
            )
        }
        if (isSelectable) SelectionContainer { content() } else content()
    }
    if (!mayBeCut) {
        body(modifier) {}
        return
    }
    val cut = remember(text) { CutState() }
    Layout(
        content = {
            Box { body(Modifier) { cut.isCut = it } }
            MoreButton(if (isOpen) "ui.text.less" else "feed.card.showMore") { if (onMore != null) onMore() else isOpen = !isOpen }
        },
        modifier = modifier,
    ) { (textBox, moreButton), constraints ->
        val loose = constraints.copy(minHeight = 0)
        val textPart = textBox.measure(loose)
        // The text was laid out just now, so this is already the answer for this very frame.
        val more = if (cut.isCut || isOpen) moreButton.measure(loose.copy(minWidth = 0)) else null
        val width = maxOf(textPart.width, more?.width ?: 0)
        layout(width, textPart.height + (more?.height ?: 0)) {
            textPart.placeRelative(0, 0)
            more?.placeRelative(0, textPart.height)
        }
    }
}

/** Written while the text is measured and read right after, so it is not a state on purpose. */
private class CutState {
    var isCut = false
}

/** Never says no to a text that is too long: even the largest letters fit twelve times on a line. */
private fun mayExceed(
    text: String,
    lines: Int,
): Boolean = text.length > lines * 12 || text.count { it == '\n' } >= lines

@Composable
private fun MoreButton(
    key: String,
    onClick: () -> Unit,
) {
    Box(Modifier.pressable(onClick = onClick).heightIn(min = 32.dp), Alignment.CenterStart) {
        Label(tr(key), style = OnvoTheme.type.meta.copy(fontWeight = FontWeight.SemiBold), color = OnvoTheme.colors.accent)
    }
}

/** The same text with its links, for a layout of your own. */
@Composable
fun rememberLinkedText(
    text: String,
    linkColor: Color = OnvoTheme.colors.accent,
    isMention: (String) -> Boolean = { true },
    onMention: ((String) -> Unit)? = null,
    onHashtag: ((String) -> Unit)? = null,
    onLink: ((String) -> Unit)? = null,
    onGame: ((game: String, url: String) -> Unit)? = null,
): AnnotatedString {
    // Handlers are often new lambdas. The text only depends on which of them are there.
    val mention by rememberUpdatedState(onMention)
    val hashtag by rememberUpdatedState(onHashtag)
    val web by rememberUpdatedState(onLink)
    val game by rememberUpdatedState(onGame)
    return remember(text, linkColor, isMention, onMention != null, onHashtag != null, onLink != null, onGame != null) {
        val links = if (onMention == null && onHashtag == null && onLink == null && onGame == null) emptyList() else ContentLinks.find(text)
        if (links.isEmpty()) return@remember AnnotatedString(text)
        val name =
            TextLinkStyles(
                SpanStyle(color = linkColor, fontWeight = FontWeight.SemiBold),
                pressedStyle = SpanStyle(linkColor.copy(alpha = 0.6f)),
            )
        val address =
            TextLinkStyles(
                SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline),
                pressedStyle = SpanStyle(linkColor.copy(alpha = 0.6f)),
            )
        buildAnnotatedString {
            append(text)
            for (link in links) {
                val (styles, action) =
                    when (link) {
                        is ContentLink.Mention ->
                            if (onMention == null || !isMention(link.username)) continue else name to { mention?.invoke(link.username) }
                        is ContentLink.Hashtag -> if (onHashtag == null) continue else name to { hashtag?.invoke(link.tag) }
                        is ContentLink.Web -> if (onLink == null) continue else address to { web?.invoke(link.url) }
                        is ContentLink.Game ->
                            when {
                                onGame != null -> address to { game?.invoke(link.game, link.url) }
                                onLink != null -> address to { web?.invoke(link.url) }
                                else -> continue
                            }
                    }
                addLink(LinkAnnotation.Clickable("content", styles) { action() }, link.start, link.end)
            }
        }
    }
}

/** For a single line of what people wrote, such as a preview or a bio, without links. */
fun TextStyle.autoDirection(): TextStyle = copy(textDirection = TextDirection.Content)
