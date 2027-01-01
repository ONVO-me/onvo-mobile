package me.onvo.shared.posts.desk

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalClipboard
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.LocalToasts
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.text.tr
import me.onvo.domain.people.Author
import me.onvo.domain.posts.Post
import me.onvo.navigation.LocalNavigator
import me.onvo.shared.people.rememberPeopleActions
import me.onvo.shared.posts.postServices
import me.onvo.shared.posts.sheets.EditPostSheet
import me.onvo.shared.posts.sheets.ReactionsSheet

/** What is open on the desk of a page. */
@Stable
class PostDeskState {
    internal var editing by mutableStateOf<Post?>(null)
    internal var deleting by mutableStateOf<Post?>(null)
    internal var restoring by mutableStateOf<Post?>(null)
    internal var reactions by mutableStateOf<Post?>(null)
    internal var blocking by mutableStateOf<Author?>(null)

    /** Something covers the posts, so nobody is reading them. */
    val isBusy: Boolean get() = editing != null || deleting != null || restoring != null || reactions != null || blocking != null
}

private val LocalPostDesk = staticCompositionLocalOf<PostDeskState?> { null }

/**
 * Put it around a page with posts. It gives every card in [content] its [LocalPostCommands] and
 * holds their sheets and questions, so that a card which scrolls away or is removed does not take
 * its open sheet along. Inside of another desk it does nothing.
 */
@Composable
fun PostDesk(
    state: PostDeskState = remember { PostDeskState() },
    content: @Composable () -> Unit,
) {
    val services = postServices()
    if (services == null || LocalPostDesk.current != null) {
        content()
        return
    }
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val people = rememberPeopleActions()
    val haptics = rememberHaptics()
    val clipboard = LocalClipboard.current
    val commands =
        remember(services, navigator, toasts, people, haptics, clipboard, state) {
            LivePostCommands(services, navigator, toasts, people, haptics, clipboard, state)
        }
    LaunchedEffect(commands) { commands.watchFailures() }
    CompositionLocalProvider(LocalPostCommands provides commands, LocalPostDesk provides state) {
        content()
        Questions(state, commands)
    }
}

@Composable
private fun Questions(
    state: PostDeskState,
    commands: LivePostCommands,
) {
    state.editing?.let { post -> EditPostSheet(post, onDismiss = { state.editing = null }) }
    state.reactions?.let { post -> ReactionsSheet(post, onDismiss = { state.reactions = null }) }
    state.deleting?.let { post ->
        ConfirmDialog(
            title = tr(if (post.isComment) "feed.delete.reply.title" else "confirm.deletePostTitle"),
            message =
                tr(
                    when {
                        post.isComment -> "feed.delete.reply.text"
                        post.question != null -> "confirm.deletePostBody"
                        else -> "feed.delete.post.text"
                    },
                ),
            confirmTitle = tr("confirm.delete"),
            onConfirm = { commands.delete(post) },
            onDismiss = { state.deleting = null },
            isDestructive = true,
        )
    }
    state.restoring?.let { post ->
        ConfirmDialog(
            title = tr("inbox.restore.title"),
            message = tr("inbox.restore.text"),
            confirmTitle = tr("inbox.restore"),
            onConfirm = { commands.restore(post) },
            onDismiss = { state.restoring = null },
            isDestructive = false,
        )
    }
    state.blocking?.let { person ->
        ConfirmDialog(
            title = tr("confirm.blockTitle", "username" to person.username),
            message = tr("confirm.blockBody"),
            confirmTitle = tr("confirm.block"),
            onConfirm = { commands.block(person) },
            onDismiss = { state.blocking = null },
            isDestructive = true,
        )
    }
}
