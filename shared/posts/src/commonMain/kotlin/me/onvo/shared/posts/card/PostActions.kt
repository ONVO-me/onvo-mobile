package me.onvo.shared.posts.card

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
import me.onvo.core.format.OnvoFormat
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.motion.AnimatedCount
import me.onvo.design.motion.pop
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.posts.EngagementKind
import me.onvo.domain.posts.Post
import me.onvo.shared.posts.desk.LocalPostCommands

/**
 * Reply, repost, like, share and save, spread over the width of the words. The icons start exactly
 * below the first letter and end below the menu.
 *
 * @param onReply in its own thread the reply button wakes the field instead of opening the thread.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PostActions(
    post: Post,
    modifier: Modifier = Modifier,
    onReply: (() -> Unit)? = null,
) {
    val commands = LocalPostCommands.current
    val reply = onReply ?: { commands.reply(post) }
    if (LocalDensity.current.fontScale > 1.3f) {
        // The numbers need the room, so the row may break.
        FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.lg)) {
            ReplyAction(post, reply)
            if (post.canRepost) RepostAction(post)
            LikeAction(post)
            if (post.canRepost) ShareAction(post)
            SaveAction(post)
        }
        return
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { ReplyAction(post, reply) }
        if (post.canRepost) Box(Modifier.weight(1f)) { RepostAction(post) }
        Box(Modifier.weight(1f)) { LikeAction(post) }
        if (post.canRepost) ShareAction(post)
        // The free space of its touch area lies outside of the column.
        SaveAction(post, Modifier.offset(x = EDGE))
    }
}

/** Half of what a touch area is wider than its icon. */
private val EDGE = 12.dp

@Composable
private fun ReplyAction(
    post: Post,
    onReply: () -> Unit,
) = PostAction(OnvoIcon.Comment, tr("post.reply"), onReply, count = post.counts.replies)

@Composable
fun LikeAction(
    post: Post,
    modifier: Modifier = Modifier,
) {
    val commands = LocalPostCommands.current
    val likes = post.counts.likes
    PostAction(
        icon = OnvoIcon.Heart,
        label = tr("post.like"),
        onClick = { commands.toggle(EngagementKind.Like, post) },
        modifier = modifier,
        count = likes,
        isOn = post.viewer.liked,
        tint = OnvoTheme.colors.heart,
        longClickLabel = tr("postMenu.viewInteractions"),
        onLongClick = if (likes > 0) ({ commands.showReactions(post) }) else null,
    )
}

@Composable
private fun SaveAction(
    post: Post,
    modifier: Modifier = Modifier,
) {
    val commands = LocalPostCommands.current
    PostAction(
        icon = OnvoIcon.Bookmark,
        label = tr("post.bookmark"),
        onClick = { commands.toggle(EngagementKind.Save, post) },
        modifier = modifier,
        isOn = post.viewer.bookmarked,
    )
}

@Composable
private fun ShareAction(post: Post) {
    val commands = LocalPostCommands.current
    PostAction(OnvoIcon.Share, tr("post.share"), { commands.share(post) })
}

/** A repost and a quote are two ways to pass a post on, so the button asks which. */
@Composable
private fun RepostAction(post: Post) {
    val commands = LocalPostCommands.current
    val isOn = post.viewer.reposted
    var isOpen by remember { mutableStateOf(false) }
    Box {
        PostAction(
            icon = OnvoIcon.Repost,
            label = tr("post.repost"),
            onClick = { isOpen = true },
            count = post.counts.reposts,
            isOn = isOn,
            tint = OnvoTheme.colors.repost,
        )
        if (isOpen) {
            OnvoMenu(
                isOpen = true,
                onDismiss = { isOpen = false },
                items =
                    persistentListOf(
                        MenuEntry(tr(if (isOn) "feed.a11y.undoRepost" else "post.repost"), OnvoIcon.Repost) {
                            commands.toggle(EngagementKind.Repost, post)
                        },
                        MenuEntry(tr("postMenu.quote"), OnvoIcon.Quote) { commands.quote(post) },
                    ),
            )
        }
    }
}

/** An icon and its number, 48 dp to touch, starting exactly at the left edge of the icon. */
@Composable
fun PostAction(
    icon: OnvoIcon,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    count: Int = 0,
    isOn: Boolean = false,
    tint: Color = OnvoTheme.colors.accent,
    longClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val color = if (isOn) tint else OnvoTheme.colors.textSecondary
    val growth = LocalDensity.current.fontScale.coerceIn(1f, 1.5f)
    Row(
        modifier
            .heightIn(min = OnvoSize.touch)
            .widthIn(min = OnvoSize.touch - EDGE)
            .pressable(
                onClick = onClick,
                scale = 0.9f,
                longClickLabel = longClickLabel.takeIf { onLongClick != null },
                onLongClick = onLongClick,
            ).semantics {
                contentDescription = label
                if (isOn) selected = true
                if (count > 0) stateDescription = OnvoFormat.grouped(count)
            },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.pop(isOn), isSolid = isOn, size = 20.dp * growth, tint = color)
        if (count > 0) {
            AnimatedCount(
                count,
                Modifier.clearAndSetSemantics {},
                style = OnvoTheme.type.meta,
                color = color,
                text = { OnvoFormat.compact(it) },
            )
        }
    }
}
