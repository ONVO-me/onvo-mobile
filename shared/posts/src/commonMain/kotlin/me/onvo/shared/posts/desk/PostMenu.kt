package me.onvo.shared.posts.desk

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.text.Strings
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.domain.posts.Post

/**
 * The entries behind the three dots, a long press and the actions of TalkBack.
 *
 * @param threadOwner who the post around a reply belongs to: only they can delete replies.
 * @param onReply null opens the thread with the keyboard up.
 */
fun PostCommands.menu(
    post: Post,
    language: String,
    threadOwner: Author? = null,
    onReply: (() -> Unit)? = null,
): ImmutableList<MenuEntry> {
    val may = permissions(post, threadOwner?.id)

    fun entry(
        key: String,
        icon: OnvoIcon,
        startsSection: Boolean = false,
        isDestructive: Boolean = false,
        action: () -> Unit,
    ) = MenuEntry(Strings.text(key, language), icon, isDestructive, startsSection = startsSection, onClick = action)

    val taking =
        buildList {
            add(entry("postMenu.addReply", OnvoIcon.Reply) { onReply?.invoke() ?: reply(post) })
            if (may.canQuote) add(entry("postMenu.quote", OnvoIcon.Quote) { quote(post) })
            if (may.canShare) add(entry("post.share", OnvoIcon.Share) { share(post) })
            if (may.canCopyLink) add(entry("postMenu.copyLink", OnvoIcon.Link) { copyLink(post, threadOwner) })
            if (may.canCopyText) add(entry("feed.menu.copyText", OnvoIcon.Copy) { copyText(post) })
            if (may.canSeeReactions) add(entry("postMenu.viewInteractions", OnvoIcon.People) { showReactions(post) })
        }
    val changing =
        buildList {
            if (may.canEdit) {
                add(entry(if (post.isComment) "feed.menu.editReply" else "postMenu.edit", OnvoIcon.Pencil) { edit(post) })
            }
            if (may.canRestore) {
                add(entry("inbox.restore", OnvoIcon.Undo) { askToRestore(post) })
            }
            if (may.canHide) add(entry("postMenu.hide", OnvoIcon.EyeOff) { hide(post) })
            if (may.canReport) {
                add(entry(if (post.isComment) "feed.menu.reportReply" else "postMenu.report", OnvoIcon.Flag) { report(post) })
            }
            val author = post.author
            if (may.canBlock && author != null) {
                val title = Strings.text("postMenu.block", language, mapOf("username" to author.username))
                add(MenuEntry(title, OnvoIcon.Ban, isDestructive = true) { askToBlock(author) })
            }
            if (may.canDelete) {
                val key = if (post.isComment) "feed.menu.deleteReply" else "postMenu.delete"
                add(entry(key, OnvoIcon.Trash, isDestructive = true) { askToDelete(post) })
            }
        }
    val rest = changing.mapIndexed { index, item -> if (index == 0) item.copy(startsSection = true) else item }
    return (taking + rest).toImmutableList()
}

/** The three dots at the end of a name line. Their touch area does not push the line apart. */
@Composable
fun PostMenuButton(
    post: Post,
    modifier: Modifier = Modifier,
    isOpen: Boolean,
    onOpenChange: (Boolean) -> Unit,
    threadOwner: Author? = null,
    onReply: (() -> Unit)? = null,
) {
    val commands = LocalPostCommands.current
    val language = LocalLanguage.current
    Box(modifier.offset(x = 12.dp).takingHeight()) {
        val label = tr("post.menu")
        Box(
            Modifier
                .size(44.dp)
                .pressable(onClick = { onOpenChange(true) }, scale = 0.9f)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) { Icon(OnvoIcon.More, null, size = 20.dp, tint = OnvoTheme.colors.textSecondary) }
        if (isOpen) {
            val items = remember(post, threadOwner, language) { commands.menu(post, language, threadOwner, onReply) }
            OnvoMenu(isOpen = true, onDismiss = { onOpenChange(false) }, items = items)
        }
    }
}

/** Reports the height of a line of text, so the button may be taller than the line it stands in. */
private fun Modifier.takingHeight(): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    val height = 22.dp.roundToPx()
    layout(placeable.width, height) { placeable.place(0, (height - placeable.height) / 2) }
}
