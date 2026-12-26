package me.onvo.shared.posts.text

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection as LineDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.core.format.ContentLink
import me.onvo.core.format.ContentLinks
import me.onvo.core.format.TextDirection
import me.onvo.design.controls.pressable
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.shared.posts.desk.LocalPostCommands
import me.onvo.shared.posts.desk.PostCommands

/** Long texts in a list end after this many lines with a way to the rest. */
private const val CUT_LINES = 12

/**
 * What somebody wrote, as they wrote it: words with their links, and code in its colors. Direction
 * and alignment follow the text and not the language of the app.
 *
 * @param onMore opens the whole text. Null shows all of it here.
 */
@Composable
fun PostBody(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = OnvoTheme.type.callout,
    onMore: (() -> Unit)? = null,
) {
    val passages = remember(text) { postPassages(text) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        for (passage in passages) {
            when (passage) {
                is PostPassage.Words -> Words(passage.text, style, onMore)
                is PostPassage.Code -> {
                    val isCut = onMore != null && passage.code.count { it == '\n' } >= CUT_LINES
                    CodeBlock(passage.code, passage.language, maxLines = if (isCut) CUT_LINES else Int.MAX_VALUE)
                    if (isCut) ShowMore(onMore)
                }
            }
        }
    }
}

@Composable
private fun Words(
    text: String,
    style: TextStyle,
    onMore: (() -> Unit)?,
) {
    val commands = LocalPostCommands.current
    val link = OnvoTheme.colors.accent
    val words = remember(text, commands, link) { linked(text, commands, SpanStyle(color = link, fontWeight = FontWeight.SemiBold)) }
    val shown = style.directed(text)
    if (onMore == null || !mayBeLong(text)) {
        Text(words, Modifier.fillMaxWidth(), style = shown, color = OnvoTheme.colors.text)
        return
    }
    // Known while measuring, so the button is there in the first frame and no row grows later.
    val isCut = remember(text) { booleanArrayOf(false) }
    Layout(
        content = {
            Text(
                words,
                style = shown,
                color = OnvoTheme.colors.text,
                maxLines = CUT_LINES,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { isCut[0] = it.hasVisualOverflow },
            )
            ShowMore(onMore)
        },
    ) { (textPart, morePart), constraints ->
        val body = textPart.measure(constraints.copy(minWidth = constraints.maxWidth, minHeight = 0))
        val more = if (isCut[0]) morePart.measure(constraints.copy(minWidth = 0, minHeight = 0)) else null
        layout(constraints.maxWidth, body.height + (more?.height ?: 0)) {
            body.placeRelative(0, 0)
            more?.placeRelative(0, body.height)
        }
    }
}

@Composable
private fun ShowMore(onMore: () -> Unit) {
    Text(
        tr("feed.card.showMore"),
        Modifier.pressable(onClick = onMore).padding(vertical = 6.dp),
        style = OnvoTheme.type.meta.copy(fontWeight = FontWeight.SemiBold),
        color = OnvoTheme.colors.accent,
    )
}

/** Lets a text run the way it was written, whatever the language of the app is. */
@Composable
fun TextStyle.directed(text: String): TextStyle = remember(this, text) {
    val direction =
        when (TextDirection.ofFirstLetter(text)) {
            true -> LineDirection.Rtl
            false -> LineDirection.Ltr
            null -> LineDirection.Content
        }
    copy(textDirection = direction)
}

/** Short texts are most of a feed, and they need no second look. */
private fun mayBeLong(text: String): Boolean = text.length > 220 || text.count { it == '\n' } >= CUT_LINES

private fun linked(
    text: String,
    commands: PostCommands,
    style: SpanStyle,
): AnnotatedString {
    val links = postLinks(text)
    if (links.isEmpty()) return AnnotatedString(text)
    val styles = TextLinkStyles(style)
    return buildAnnotatedString {
        append(text)
        for (link in links) {
            addLink(LinkAnnotation.Clickable(link.start.toString(), styles) { commands.follow(link) }, link.start, link.end)
        }
    }
}

/** People and addresses. A tag leads nowhere, because the server has no list of its posts. */
internal fun postLinks(text: String): List<ContentLink> = ContentLinks.find(text).filterNot { it is ContentLink.Hashtag }

internal fun PostCommands.follow(link: ContentLink) {
    when (link) {
        is ContentLink.Mention -> openProfile(link.username)
        is ContentLink.Hashtag -> Unit
        is ContentLink.Web -> openUrl(link.url)
        is ContentLink.Game -> openUrl(link.url)
    }
}
