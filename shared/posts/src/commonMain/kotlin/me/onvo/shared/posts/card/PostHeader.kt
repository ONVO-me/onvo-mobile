package me.onvo.shared.posts.card

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.time.Instant
import me.onvo.core.format.OnvoFormat
import me.onvo.design.badges.MemberName
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.domain.posts.PostAudience
import me.onvo.shared.posts.desk.LocalPostCommands

/**
 * Name, seals, handle, time and menu in one line. The handle gives way first, the time and the
 * menu never do. With large text, or when it [isStacked], the handle stands below the name.
 *
 * @param createdAt null where the exact time stands somewhere else.
 * @param isLink false inside something that is a button as a whole.
 */
@Composable
fun PostHeader(
    author: Author,
    createdAt: Instant?,
    modifier: Modifier = Modifier,
    isStacked: Boolean = false,
    isLink: Boolean = true,
    menu: @Composable () -> Unit = {},
) {
    val isLarge = LocalDensity.current.fontScale > 1.3f
    val hasTwoLines = isStacked || isLarge
    // A large name needs the whole line, so the time goes below with the handle.
    val hasTimeBelow = isLarge && !author.isGuest
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Name(author, isLink)
                if (!hasTwoLines && !author.isGuest) Handle(author, Modifier.weight(1f, fill = false).unlessCramped())
            }
            if (createdAt != null && !hasTimeBelow) PostTime(createdAt, Modifier.padding(start = OnvoSpacing.sm))
            menu()
        }
        if (hasTwoLines && !author.isGuest) {
            Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                Handle(author, Modifier.weight(1f, fill = false))
                if (createdAt != null && hasTimeBelow) PostTime(createdAt)
            }
        }
    }
}

@Composable
private fun Name(
    author: Author,
    isLink: Boolean,
) {
    val commands = LocalPostCommands.current
    val style = OnvoTheme.type.label
    if (author.isGuest) {
        Text(tr("guest.name"), style = style, color = OnvoTheme.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        return
    }
    MemberName(
        name = author.name,
        modifier = if (isLink) Modifier.pressable(onClick = { commands.openProfile(author) }) else Modifier,
        isVerified = author.isVerified,
        membershipBadge = author.membershipBadge,
        creatorBadge = author.creatorBadge,
        badges = author.badges,
        style = style,
    )
}

@Composable
private fun Handle(
    author: Author,
    modifier: Modifier = Modifier,
) {
    Text(
        OnvoFormat.leftToRight("@" + author.username),
        modifier,
        style = OnvoTheme.type.meta.copy(textDirection = TextDirection.Ltr),
        color = OnvoTheme.colors.textSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** A handle with only a letter or two left says nothing, so it makes room for the name. */
private fun Modifier.unlessCramped(): Modifier = layout { measurable, constraints ->
    val wanted = measurable.maxIntrinsicWidth(constraints.maxHeight)
    if (wanted > constraints.maxWidth && constraints.maxWidth < 52.dp.roundToPx()) {
        return@layout layout(0, 0) {}
    }
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
}

/** Who else can see a post that is not for everybody. */
@Composable
fun PostAudienceLine(
    audience: PostAudience,
    modifier: Modifier = Modifier,
) {
    if (audience == PostAudience.Public) return
    val isPrivate = audience == PostAudience.Private
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (isPrivate) OnvoIcon.Lock else OnvoIcon.People, null, size = 14.dp, tint = OnvoTheme.colors.textSecondary)
        Text(
            tr(if (isPrivate) "compose.private" else "compose.followers"),
            style = OnvoTheme.type.caption,
            color = OnvoTheme.colors.textSecondary,
        )
    }
}
