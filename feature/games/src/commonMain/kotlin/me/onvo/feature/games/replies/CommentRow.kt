package me.onvo.feature.games.replies

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoFormat
import me.onvo.design.badges.BadgeMark
import me.onvo.design.badges.BadgeSeal
import me.onvo.design.components.FlowLayout
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.contextMenu
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.Haptic
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.motion.AnimatedCount
import me.onvo.design.motion.pop
import me.onvo.design.text.ContentText
import me.onvo.design.text.Label
import me.onvo.design.text.RelativeTimeText
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GameComment
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.shared.cards.game.GameWords
import me.onvo.shared.people.toBadge

/** What a tap on a comment does. */
internal class CommentTaps(
    val onIntent: (RepliesIntent) -> Unit,
    val reply: (GameComment) -> Unit,
    val edit: (GameComment) -> Unit = {},
    val copy: (GameComment) -> Unit,
    val delete: (GameComment) -> Unit,
    val report: (GameComment) -> Unit,
)

/** One comment, or one reply below a comment. */
@Composable
internal fun CommentRow(
    comment: GameComment,
    state: RepliesState,
    taps: CommentTaps,
    modifier: Modifier = Modifier,
    isReply: Boolean = false,
    isThreadOpen: Boolean = false,
) {
    val navigator = LocalNavigator.current
    val openAuthor = { navigator.open(Route.Profile(comment.username)) }
    val menu = commentMenu(comment, state, taps)
    Row(
        modifier.fillMaxWidth().contextMenu(menu, header = comment.name),
        Arrangement.spacedBy(10.dp),
    ) {
        Avatar(
            comment.avatarUrl,
            comment.name,
            size = if (isReply) 28.dp else 36.dp,
            label = comment.name,
            isBusiness = comment.isBusiness,
            onClick = openAuthor,
        )
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Heading(comment, state, openAuthor)
            ContentText(
                comment.body,
                style = OnvoTheme.type.callout,
                maxLines = 8,
                isExpandable = true,
                onMention = { navigator.open(Route.Profile(it)) },
                onLink = navigator::openUrl,
            )
            Buttons(comment, state, taps, menu, isReply, isThreadOpen)
        }
    }
}

@Composable
private fun Heading(
    comment: GameComment,
    state: RepliesState,
    onAuthor: () -> Unit,
) {
    val colors = OnvoTheme.colors
    val caption = OnvoTheme.type.caption.copy(fontWeight = FontWeight.SemiBold)
    FlowLayout(spacing = 7.dp, lineSpacing = 2.dp) {
        Label(
            comment.displayName ?: GameWords.handle(comment.username),
            Modifier.align(Alignment.CenterVertically).pressable(onClick = onAuthor),
            color = colors.text,
        )
        val marks =
            BadgeMark.marks(
                isVerified = false,
                membership = comment.membershipBadge,
                creatorStyle = comment.creatorBadge,
                badges = comment.badges,
                isBusiness = comment.isBusiness,
                affiliation = comment.affiliation?.toBadge(),
            )
        for (mark in marks) {
            BadgeSeal(mark, size = 14.dp, modifier = Modifier.align(Alignment.CenterVertically))
        }
        val stars = state.stars(comment)
        if (state.isCreator(comment)) {
            Label(
                tr("games.replies.creator"),
                Modifier
                    .align(
                        Alignment.CenterVertically,
                    ).clip(OnvoShape.pill)
                    .background(colors.accentSoft)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                caption,
                colors.accent,
            )
        } else if (stars != null) {
            val spoken = tr("games.replies.stars", "n" to stars)
            Row(
                Modifier.align(Alignment.CenterVertically).clearAndSetSemantics { contentDescription = spoken },
                Arrangement.spacedBy(3.dp),
                Alignment.CenterVertically,
            ) {
                Icon(OnvoIcon.Star, null, isSolid = true, size = 13.dp, tint = colors.star)
                Label("$stars", style = caption.tabular(), color = colors.text)
            }
        }
        comment.createdAt?.let { RelativeTimeText(it, Modifier.align(Alignment.CenterVertically), color = colors.textTertiary) }
        if (comment.isEdited) {
            Label(
                "· ${tr("inbox.message.edited")}",
                Modifier.align(Alignment.CenterVertically),
                OnvoTheme.type.caption,
                colors.textTertiary,
            )
        }
    }
}

@Composable
private fun Buttons(
    comment: GameComment,
    state: RepliesState,
    taps: CommentTaps,
    menu: List<MenuEntry>,
    isReply: Boolean,
    isThreadOpen: Boolean,
) {
    var isMenuOpen by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        FlowLayout(Modifier.weight(1f), spacing = OnvoSpacing.lg, lineSpacing = 0.dp) {
            if (state.isMember || comment.likes > 0) Like(comment, state.isMember) { taps.onIntent(RepliesIntent.Like(comment)) }
            if (state.isMember && !isReply) Words(tr("games.replies.reply")) { taps.reply(comment) }
            if (!isReply && comment.replyCount > 0) {
                Words(if (isThreadOpen) tr("games.replies.hide") else trPlural("games.replies.view", comment.replyCount)) {
                    taps.onIntent(RepliesIntent.ToggleThread(comment))
                }
            }
        }
        // The dots end where the text above them ends.
        Box(Modifier.offset(x = 9.dp)) {
            Box(
                Modifier.size(36.dp).pressable(label = tr("share.more"), shape = CircleShape, onClick = { isMenuOpen = true }),
                Alignment.Center,
            ) { Icon(OnvoIcon.More, null, size = 18.dp, tint = OnvoTheme.colors.textTertiary) }
            OnvoMenu(isMenuOpen, { isMenuOpen = false }, menu)
        }
    }
}

@Composable
private fun Like(
    comment: GameComment,
    isMember: Boolean,
    onClick: () -> Unit,
) {
    val colors = OnvoTheme.colors
    val label = tr("games.replies.like")
    val tap = if (isMember) Modifier.pressable(onClick = onClick, haptic = Haptic.Tap, scale = 0.9f) else Modifier
    Row(
        tap
            .semantics(mergeDescendants = true) {
                contentDescription = label
                selected = comment.liked
                if (comment.likes > 0) stateDescription = "${comment.likes}"
            }.heightIn(min = 36.dp),
        Arrangement.spacedBy(5.dp),
        Alignment.CenterVertically,
    ) {
        Icon(
            OnvoIcon.Heart,
            null,
            Modifier.pop(comment.liked),
            isSolid = comment.liked,
            size = 18.dp,
            tint = if (comment.liked) colors.heart else colors.textSecondary,
        )
        if (comment.likes > 0) {
            AnimatedCount(
                comment.likes,
                Modifier.clearAndSetSemantics {
                },
                OnvoTheme.type.meta.tabular(),
                colors.textSecondary,
            ) { OnvoFormat.compact(it) }
        }
    }
}

@Composable
private fun Words(
    title: String,
    onClick: () -> Unit,
) = Box(Modifier.pressable(onClick = onClick).heightIn(min = 36.dp), Alignment.Center) {
    Label(title, style = OnvoTheme.type.meta.copy(fontWeight = FontWeight.SemiBold), color = OnvoTheme.colors.textSecondary)
}

@Composable
private fun commentMenu(
    comment: GameComment,
    state: RepliesState,
    taps: CommentTaps,
): List<MenuEntry> = buildList {
    add(MenuEntry(tr("games.replies.copy"), OnvoIcon.Copy) { taps.copy(comment) })
    if (comment.mine) {
        add(MenuEntry(tr("games.replies.edit"), OnvoIcon.Pencil, startsSection = true) { taps.edit(comment) })
        add(MenuEntry(tr("games.replies.delete"), OnvoIcon.Trash, isDestructive = true) { taps.delete(comment) })
    } else {
        add(MenuEntry(tr("games.report.reply"), OnvoIcon.Flag, isDestructive = true, startsSection = true) { taps.report(comment) })
    }
}
