package me.onvo.shared.posts.card

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.domain.posts.Post
import me.onvo.shared.people.AuthorAvatar
import me.onvo.shared.people.AuthorRing
import me.onvo.shared.posts.desk.LocalPostCommands
import me.onvo.shared.posts.media.PostLink
import me.onvo.shared.posts.media.PostMediaView
import me.onvo.shared.posts.text.PostBody

/** What stands inside a row that TalkBack reads as one. */
fun Modifier.silent(): Modifier = clearAndSetSemantics {}

/** "Maya reposted", with her small face at the end of the column of faces. */
@Composable
fun RepostLine(
    person: Author,
    modifier: Modifier = Modifier,
) {
    val commands = LocalPostCommands.current
    Row(
        modifier.pressable(onClick = { commands.openProfile(person) }).padding(bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(PostMetrics.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(PostMetrics.face), contentAlignment = Alignment.CenterEnd) {
            AuthorAvatar(person, size = 20.dp, ring = AuthorRing.None, opens = false)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(OnvoIcon.Repost, null, size = 14.dp, tint = OnvoTheme.colors.textSecondary)
            Text(
                tr("post.repostedBy", "name" to person.name),
                style = OnvoTheme.type.caption.copy(fontWeight = FontWeight.SemiBold),
                color = OnvoTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** "Replying to @maya" and the start of what they said, above a comment without its thread. */
@Composable
fun ReplyContextLine(
    post: Post,
    modifier: Modifier = Modifier,
) {
    val parent = post.replyTo
    val line =
        parent?.let { tr("feed.card.replyingTo", "name" to PostSpeech.parentName(it, LocalLanguage.current)) } ?: tr("post.viewThread")
    Row(
        modifier.padding(start = PostMetrics.gutter, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(OnvoIcon.Reply, null, size = 14.dp, tint = OnvoTheme.colors.textSecondary)
        Text(
            line,
            style = OnvoTheme.type.caption.copy(fontWeight = FontWeight.SemiBold),
            color = OnvoTheme.colors.textSecondary,
            maxLines = 1,
        )
        parent?.body?.takeIf { it.isNotBlank() }?.let {
            Text(
                it,
                Modifier.weight(1f),
                style = OnvoTheme.type.caption,
                color = OnvoTheme.colors.textTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * The question a post answers. A line leads from its face to the face of the author.
 *
 * @param menu the question stands on top, so the menu of the post is here.
 */
@Composable
fun PostQuestion(
    post: Post,
    modifier: Modifier = Modifier,
    menu: @Composable () -> Unit,
) {
    val question = post.question ?: return
    PostColumns(face = { PostFace(question.writer, Modifier.silent()) }, modifier = modifier, leadsDown = true, bottom = OnvoSpacing.lg) {
        PostHeader(question.writer, question.createdAt, Modifier.silent(), menu = menu)
        val body = question.body
        if (!body.isNullOrBlank()) PostBody(body, Modifier.silent().padding(top = 2.dp))
        val media = question.media
        // Which part was harmful is not known, so a flagged post does not show it either.
        if (media != null && !post.isFlagged) PostMediaView(post, media, Modifier.padding(top = OnvoSpacing.md), isQuestion = true)
    }
}

/** The words, the media and the quote of a post, below its header. */
@Composable
internal fun PostContent(
    post: Post,
    onMore: () -> Unit,
) {
    val body = post.body
    val hasMore = post.media != null || post.quoteId != null
    val hasLink = !hasMore && !body.isNullOrBlank()
    if (body.isNullOrBlank() && !hasMore) return
    // Words sit close to the name, everything with a frame keeps its distance.
    val startsWithFrame = post.isFlagged || body.isNullOrBlank()
    Box(Modifier.padding(top = if (startsWithFrame) 5.dp else 0.dp)) {
        FlaggedGate(post) {
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            ) {
                if (!body.isNullOrBlank()) PostBody(body, Modifier.silent(), onMore = onMore)
                post.media?.let { PostMediaView(post, it) }
                PostQuote(post)
                if (hasLink) PostLink(post)
            }
        }
    }
}
