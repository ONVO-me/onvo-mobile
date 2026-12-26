package me.onvo.shared.posts.card

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoFormat
import me.onvo.design.badges.MemberName
import me.onvo.design.controls.pressable
import me.onvo.design.media.Avatar
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.domain.posts.Post
import me.onvo.shared.posts.desk.LocalPostCommands
import me.onvo.shared.posts.text.directed

/** The post inside a post, or the words for one that is gone. */
@Composable
fun PostQuote(
    post: Post,
    modifier: Modifier = Modifier,
) {
    val quote = post.quote
    if (quote != null) {
        QuoteCard(quote, modifier)
    } else if (post.quoteId != null) {
        Text(
            tr("feed.card.unavailable"),
            modifier.fillMaxWidth().border(1.dp, OnvoTheme.colors.hairline, OnvoShape.xl).padding(14.dp),
            style = OnvoTheme.type.meta,
            color = OnvoTheme.colors.textSecondary,
        )
    }
}

/** @param opens false where the card is only a picture of the post, as in the composer. */
@Composable
fun QuoteCard(
    quote: Post.Quote,
    modifier: Modifier = Modifier,
    opens: Boolean = true,
) {
    val commands = LocalPostCommands.current
    val postId = quote.postId.takeIf { opens }
    val author = quote.writer
    val body = quote.body?.takeIf { it.isNotBlank() }
    val spoken = PostSpeech.quote(quote, LocalLanguage.current)
    Column(
        modifier
            .fillMaxWidth()
            .then(if (postId == null) Modifier else Modifier.pressable(onClick = { commands.openThread(postId) }))
            .border(1.dp, OnvoTheme.colors.hairline, OnvoShape.xl)
            .padding(14.dp)
            // Below the click, so the card stays a button.
            .clearAndSetSemantics { contentDescription = spoken },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        QuoteAuthor(author)
        if (body == null) {
            Text(tr("feed.card.viewPost"), style = OnvoTheme.type.meta, color = OnvoTheme.colors.accent)
        } else {
            Text(
                body,
                Modifier.fillMaxWidth(),
                style = OnvoTheme.type.meta.directed(body),
                color = OnvoTheme.colors.text,
                maxLines = 6,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun QuoteAuthor(author: Author) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(author.avatarUrl, author.name, size = 22.dp, isGuest = author.isGuest)
        if (author.isGuest) {
            Text(tr("guest.name"), style = OnvoTheme.type.meta, color = OnvoTheme.colors.text, maxLines = 1)
            return@Row
        }
        MemberName(
            author.name,
            isVerified = author.isVerified,
            membershipBadge = author.membershipBadge,
            creatorBadge = author.creatorBadge,
            badges = author.badges,
            style = OnvoTheme.type.meta,
        )
        Text(
            OnvoFormat.leftToRight("@" + author.username),
            Modifier.weight(1f, fill = false),
            style = OnvoTheme.type.meta,
            color = OnvoTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
