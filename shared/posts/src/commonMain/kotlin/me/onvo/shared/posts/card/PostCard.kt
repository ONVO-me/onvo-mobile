package me.onvo.shared.posts.card

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.core.text.Strings
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.domain.posts.EngagementKind
import me.onvo.domain.posts.Post
import me.onvo.shared.posts.desk.LocalPostCommands
import me.onvo.shared.posts.desk.PostCommands
import me.onvo.shared.posts.desk.PostMenuButton
import me.onvo.shared.posts.desk.menu
import me.onvo.shared.posts.text.follow
import me.onvo.shared.posts.text.postLinks

/**
 * A post in a list. A tap on its text or on free space opens the thread, a long press opens the
 * menu, and everything with an action of its own keeps it.
 *
 * It stands on the page itself, from edge to edge, and ends with a thin line. What it does comes
 * from [LocalPostCommands]; put a `PostDesk` around the page.
 *
 * @param onOpen replaces opening the thread.
 */
@Composable
fun PostCard(
    post: Post,
    modifier: Modifier = Modifier,
    onOpen: (() -> Unit)? = null,
) {
    val commands = LocalPostCommands.current
    val open = onOpen ?: { commands.open(post) }
    var menuIsOpen by remember(post.id) { mutableStateOf(false) }
    val menu = @Composable { PostMenuButton(post, Modifier, menuIsOpen, { menuIsOpen = it }) }
    Column(
        modifier
            .fillMaxWidth()
            .postButton(post, onLongClick = { menuIsOpen = true }, onClick = open)
            .bottomLine()
            .padding(horizontal = OnvoSpacing.page)
            .padding(top = OnvoSpacing.lg, bottom = 2.dp),
    ) {
        if (post.isComment) ReplyContextLine(post, Modifier.silent())
        post.repostedBy?.let { RepostLine(it, Modifier.silent()) }
        if (post.question != null) PostQuestion(post, menu = menu)
        PostColumns(face = { PostFace(post.writer, Modifier.silent()) }) {
            // The question above has the menu.
            PostHeader(post.writer, post.createdAt, Modifier.silent()) { if (post.question == null) menu() }
            if (!post.isComment) PostAudienceLine(post.audience, Modifier.silent().padding(top = 2.dp))
            Column(Modifier.padding(top = 3.dp)) { PostContent(post, open) }
            PostActions(post)
        }
    }
}

/** One pressed tone instead of a shrinking row, and one stop for TalkBack with every action. */
@Composable
private fun Modifier.postButton(
    post: Post,
    onLongClick: () -> Unit,
    onClick: () -> Unit,
): Modifier {
    val commands = LocalPostCommands.current
    val language = LocalLanguage.current
    val interactions = remember { MutableInteractionSource() }
    val isPressed = interactions.collectIsPressedAsState()
    val tone = OnvoTheme.colors.card
    val spoken = remember(post, language) { PostSpeech.words(post, language) }
    val actions = remember(post, language, commands) { postSpeechActions(commands, post, language) }
    return this
        .drawBehind { if (isPressed.value) drawRect(tone) }
        .combinedClickable(
            interactionSource = interactions,
            indication = null,
            onClickLabel = tr("feed.a11y.openThread"),
            onLongClickLabel = tr("post.menu"),
            onLongClick = onLongClick,
            onClick = onClick,
        ).semantics {
            contentDescription = spoken
            customActions = actions
        }
}

/** The line that ends every row of a feed. */
@Composable
internal fun Modifier.bottomLine(): Modifier {
    val color = OnvoTheme.colors.hairline
    return drawBehind {
        val y = size.height - 0.5.dp.toPx()
        drawLine(color, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
    }
}

/** The reactions, the profile, the links and the whole menu as actions of one element. */
fun postSpeechActions(
    commands: PostCommands,
    post: Post,
    language: String,
    threadOwner: Author? = null,
    onReply: (() -> Unit)? = null,
): List<CustomAccessibilityAction> {
    fun say(
        key: String,
        vararg values: Pair<String, Any?>,
    ) = Strings.text(key, language, values.toMap())

    fun action(
        title: String,
        run: () -> Unit,
    ) = CustomAccessibilityAction(title) {
        run()
        true
    }
    return buildList {
        add(action(say(if (post.viewer.liked) "feed.a11y.removeLike" else "post.like")) { commands.toggle(EngagementKind.Like, post) })
        if (post.canRepost) {
            val title = say(if (post.viewer.reposted) "feed.a11y.undoRepost" else "post.repost")
            add(action(title) { commands.toggle(EngagementKind.Repost, post) })
        }
        val save = say(if (post.viewer.bookmarked) "feed.a11y.unsave" else "post.bookmark")
        add(action(save) { commands.toggle(EngagementKind.Save, post) })
        if (!post.isGuestAuthor) {
            add(action(say("feed.a11y.profile", "name" to post.writer.name)) { commands.openProfile(post.writer) })
        }
        val body = post.body
        if (body != null && !post.isFlagged) {
            for (link in postLinks(body)) add(action(body.substring(link.start, link.end)) { commands.follow(link) })
        }
        for (entry in commands.menu(post, language, threadOwner, onReply)) add(action(entry.title, entry.onClick))
    }
}
