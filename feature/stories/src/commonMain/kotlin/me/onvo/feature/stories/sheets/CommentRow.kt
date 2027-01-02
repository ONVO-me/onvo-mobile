package me.onvo.feature.stories.sheets

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.contextMenu
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.motion.pop
import me.onvo.design.text.ContentText
import me.onvo.design.text.RelativeTimeText
import me.onvo.design.text.formatCount
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.domain.stories.StoryComment
import me.onvo.feature.stories.logic.namedButton
import me.onvo.shared.people.AuthorAvatar
import me.onvo.shared.people.AuthorName
import me.onvo.shared.people.AuthorRing

@Composable
internal fun CommentRow(
    comment: StoryComment,
    isStoryOwner: Boolean,
    canReport: Boolean,
    /** Null when the story has ended. */
    onAnswer: (() -> Unit)?,
    onLike: () -> Unit,
    exits: CommentsExits,
    modifier: Modifier = Modifier,
    onDelete: (() -> Unit)? = null,
) {
    val author = if (comment.isAnonymous) Author.Guest else comment.author
    val menu =
        buildList {
            if (onAnswer != null) add(MenuEntry(tr("stories.reply"), OnvoIcon.Reply, onClick = onAnswer))
            add(MenuEntry(tr("stories.comments.copy"), OnvoIcon.Copy) { exits.onCopy(comment.body) })
            // Nobody knows who a guest is, so there is no account to report.
            if (canReport && !author.isGuest) {
                add(
                    MenuEntry(tr("stories.comments.reportUser", "username" to author.username), OnvoIcon.Flag, isDestructive = true) {
                        exits.onReport(author)
                    },
                )
            }
            if (onDelete != null) {
                add(MenuEntry(tr("confirm.delete"), OnvoIcon.Trash, isDestructive = true, onClick = onDelete))
            }
        }
    Row(
        modifier.fillMaxWidth().contextMenu(menu).padding(vertical = OnvoSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        val ring = if (isStoryOwner) Modifier.border(2.dp, OnvoTheme.colors.ring, CircleShape).padding(3.dp) else Modifier
        Box(ring) {
            AuthorAvatar(
                author,
                size = if (isStoryOwner) 30.dp else 36.dp,
                ring = AuthorRing.None,
                onClick = person(author, exits),
                opens = false,
            )
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                AuthorName(author, Modifier.weight(1f, fill = false), OnvoTheme.type.label)
                RelativeTimeText(comment.createdAt, style = OnvoTheme.type.caption, color = OnvoTheme.colors.textTertiary)
            }
            ContentText(
                comment.body,
                Modifier.fillMaxWidth(),
                OnvoTheme.type.callout,
                maxLines = 8,
                isExpandable = true,
                onMention = { exits.onPerson(Author("", it)) },
                onLink = exits.onLink,
            )
            if (onAnswer != null) {
                val spoken = tr("stories.comments.a11y.replyTo", "name" to author.name)
                Box(
                    Modifier.namedButton(spoken, onClick = onAnswer).heightIn(min = 32.dp).padding(end = OnvoSpacing.lg),
                    Alignment.CenterStart,
                ) {
                    Quiet(tr("stories.reply"), OnvoTheme.colors.textSecondary, Modifier.clearAndSetSemantics {})
                }
            }
        }
        CommentLike(comment, onLike)
    }
}

private fun person(
    author: Author,
    exits: CommentsExits,
): (() -> Unit)? = if (author.isGuest) null else ({ exits.onPerson(author) })

@Composable
private fun CommentLike(
    comment: StoryComment,
    onLike: () -> Unit,
) {
    val haptics = rememberHaptics()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            icon = OnvoIcon.Heart,
            label = tr(if (comment.liked) "stories.like.undo" else "stories.like"),
            onClick = {
                haptics.tap()
                onLike()
            },
            modifier = Modifier.pop(comment.liked),
            isOn = comment.liked,
            tint = OnvoTheme.colors.heart,
            size = 34.dp,
        )
        if (comment.likes > 0) {
            val label = tr("stories.like.a11y.count", "count" to comment.likes)
            Text(
                formatCount(comment.likes),
                Modifier.clearAndSetSemantics { contentDescription = label },
                style = OnvoTheme.type.caption,
                color = OnvoTheme.colors.textSecondary,
            )
        }
    }
}

/** A comment on its way, or one that did not arrive. */
@Composable
internal fun PendingCommentRow(
    comment: PendingComment,
    me: Author?,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onDiscard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val author = if (comment.isAnonymous || me == null) Author.Guest else me
    Row(
        modifier.fillMaxWidth().padding(vertical = OnvoSpacing.sm).alpha(if (comment.hasFailed) 1f else 0.6f),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        AuthorAvatar(author, size = 36.dp, ring = AuthorRing.None, opens = false)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            AuthorName(author, style = OnvoTheme.type.label)
            ContentText(comment.body, Modifier.fillMaxWidth(), OnvoTheme.type.callout)
            if (comment.hasFailed) {
                Hint(tr("stories.comments.notSent"), icon = OnvoIcon.Alert, tone = HintTone.Danger)
                Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.lg)) {
                    if (canRetry) TextButton(tr("stories.viewer.retry"), OnvoTheme.colors.accent, onRetry)
                    TextButton(tr("stories.comments.discard"), OnvoTheme.colors.textSecondary, onDiscard)
                }
            } else {
                Quiet(tr("stories.comments.sending"), OnvoTheme.colors.textSecondary)
            }
        }
    }
}

@Composable
private fun TextButton(
    title: String,
    color: Color,
    onClick: () -> Unit,
) = Box(Modifier.pressable(onClick = onClick).heightIn(min = 40.dp), Alignment.CenterStart) { Quiet(title, color) }

@Composable
private fun Quiet(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
) = Text(text, modifier, style = OnvoTheme.type.meta.copy(fontWeight = FontWeight.SemiBold), color = color)
