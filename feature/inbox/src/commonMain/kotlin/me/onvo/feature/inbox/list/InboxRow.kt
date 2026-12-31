package me.onvo.feature.inbox.list

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import me.onvo.design.badges.MemberName
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.media.GroupAvatar
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.InboxEntry
import me.onvo.domain.people.Author
import me.onvo.domain.questions.Question

/** From this text size on the parts of a row stand below each other. */
private const val LARGE_TEXT = 1.5f

/** A chat, a group or a question in the inbox: who, when, what, and whether it is new. */
@Composable
fun InboxRow(
    row: InboxRowState,
    modifier: Modifier = Modifier,
) {
    val language = LocalLanguage.current
    val words = remember(row, language) { InboxRowWords.of(row, language, Clock.System.now()) }
    Row(
        modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                contentDescription = words.spoken
                role = Role.Button
            }.heightIn(min = 76.dp)
            .padding(horizontal = OnvoSpacing.page, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InboxPicture(row.entry)
        if (LocalDensity.current.fontScale >= LARGE_TEXT) LargeWords(row, words) else Words(row, words)
    }
}

@Composable
private fun Words(
    row: InboxRowState,
    words: InboxRowWords,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
            Title(words, Modifier.weight(1f))
            Time(row, words)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
            Preview(row, words, lines = 1, Modifier.weight(1f))
            Marks(row)
        }
    }
}

@Composable
private fun LargeWords(
    row: InboxRowState,
    words: InboxRowWords,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Title(words, Modifier.fillMaxWidth(), wraps = true)
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md), verticalAlignment = Alignment.CenterVertically) {
            Time(row, words)
            Marks(row)
        }
        Preview(row, words, lines = 3, Modifier.fillMaxWidth())
    }
}

@Composable
private fun Title(
    words: InboxRowWords,
    modifier: Modifier,
    wraps: Boolean = false,
) {
    val person = words.person
    MemberName(
        name = words.title,
        modifier = modifier,
        isVerified = person?.isVerified == true,
        membershipBadge = person?.membershipBadge,
        creatorBadge = person?.creatorBadge,
        badges = person?.badges.orEmpty(),
        style = OnvoTheme.type.headline.copy(fontSize = OnvoTheme.type.callout.fontSize),
        wraps = wraps,
    )
}

@Composable
private fun Time(
    row: InboxRowState,
    words: InboxRowWords,
) {
    Text(
        words.time,
        style = OnvoTheme.type.caption.copy(fontFeatureSettings = "tnum"),
        color = if (row.isUnread) OnvoTheme.colors.text else OnvoTheme.colors.textTertiary,
        maxLines = 1,
    )
}

@Composable
private fun Preview(
    row: InboxRowState,
    words: InboxRowWords,
    lines: Int,
    modifier: Modifier,
) {
    val colors = OnvoTheme.colors
    val isFailed = row.unsent == Unsent.Failed
    val color =
        if (isFailed) {
            colors.danger
        } else if (row.isUnread) {
            colors.text
        } else {
            colors.textSecondary
        }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        when {
            isFailed -> Icon(OnvoIcon.Alert, null, isSolid = true, size = 16.dp, tint = colors.danger)
            row.wasRead == true -> Icon(OnvoIcon.CheckDouble, null, size = 17.dp, tint = colors.ring)
            row.wasRead == false -> Icon(OnvoIcon.Check, null, size = 16.dp, tint = colors.textTertiary)
        }
        Text(
            buildAnnotatedString {
                words.lead?.let { withStyle(SpanStyle(color = colors.ring, fontWeight = FontWeight.SemiBold)) { append("$it: ") } }
                append(words.preview)
            },
            style = OnvoTheme.type.meta.copy(fontWeight = if (row.isUnread) FontWeight.SemiBold else FontWeight.Medium),
            color = color,
            maxLines = lines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Marks(row: InboxRowState) {
    val colors = OnvoTheme.colors
    val entry = row.entry
    when {
        entry.isMuted -> Icon(OnvoIcon.BellOff, null, size = 16.dp, tint = colors.textTertiary)
        !row.isUnread -> Unit
        entry.unread > 0 ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (entry.mentionsViewer) {
                    Box(Modifier.size(22.dp).background(colors.action, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(OnvoIcon.Mention, null, size = 14.dp, tint = colors.onAction)
                    }
                }
                Box(
                    Modifier
                        .background(colors.action, OnvoShape.pill)
                        .defaultMinSize(minWidth = 22.dp, minHeight = 22.dp)
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (entry.unread > 99) "99+" else entry.unread.toString(),
                        style = OnvoTheme.type.caption.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                        color = colors.onAction,
                        maxLines = 1,
                    )
                }
            }
        // Lemon alone disappears on white, so the dot takes the darker tone there.
        else -> Box(Modifier.size(10.dp).background(colors.ring, CircleShape))
    }
}

internal val InboxPictureSize = 54.dp

/** The face of a row. */
@Composable
fun InboxPicture(
    entry: InboxEntry,
    size: Dp = InboxPictureSize,
) {
    when (entry) {
        is InboxEntry.Direct -> Face(entry.row.peer, size)
        is InboxEntry.Group -> GroupAvatar(entry.row.avatarUrls, size = size)
        is InboxEntry.Received -> SenderFace(entry.question, size)
        is InboxEntry.Answered -> SenderFace(entry.question, size)
        is InboxEntry.Sent -> entry.question.author?.let { Face(it, size) } ?: Avatar(null, "", size = size)
    }
}

/** Whoever asked. Without a name it is always the same mask, never a picture that came along. */
@Composable
private fun SenderFace(
    question: Question,
    size: Dp,
) {
    val author = question.author.takeUnless { question.isAnonymous }
    if (author == null) Avatar(null, "", size = size, isGuest = true) else Face(author, size)
}

@Composable
private fun Face(
    person: Author,
    size: Dp,
) = Avatar(person.avatarUrl, person.name, size = size, fallbackUrl = person.avatarUrlLarge)
