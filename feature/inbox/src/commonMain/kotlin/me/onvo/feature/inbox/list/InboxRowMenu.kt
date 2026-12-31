package me.onvo.feature.inbox.list

import androidx.compose.runtime.Composable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.design.components.SwipeAction
import me.onvo.design.components.SwipeTone
import me.onvo.design.controls.MenuEntry
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.domain.chats.InboxEntry
import me.onvo.domain.questions.Question
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.ReportKind
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.shared.people.handle

/** What the menus have to know about the account. */
data class InboxMenuContext(
    val hasPlus: Boolean = false,
    val blocked: Set<String> = emptySet(),
)

/** The swipe from the start of the line: what is good news. */
@Composable
internal fun startActions(
    row: InboxRowState,
    onIntent: (InboxRowIntent) -> Unit,
): ImmutableList<SwipeAction> {
    if (row.isShare || row.entry.unread == 0) return persistentListOf()
    return persistentListOf(
        SwipeAction(tr("inbox.swipe.read"), OnvoIcon.CheckDouble, SwipeTone.Action) { onIntent(InboxRowIntent.MarkRead(row.entry)) },
    )
}

/** The swipe from the end of the line: what puts the row away. */
@Composable
internal fun endActions(
    row: InboxRowState,
    context: InboxMenuContext,
    onIntent: (InboxRowIntent) -> Unit,
): ImmutableList<SwipeAction> {
    if (row.isShare) return persistentListOf()
    return when (val entry = row.entry) {
        is InboxEntry.Direct -> {
            val isMuted = row.entry.isMuted
            persistentListOf(
                SwipeAction(
                    tr(if (isMuted) "inbox.swipe.unmute" else "inbox.swipe.mute"),
                    if (isMuted) OnvoIcon.Bell else OnvoIcon.BellOff,
                ) {
                    onIntent(InboxRowIntent.SetMuted(row.entry, !isMuted))
                },
                SwipeAction(tr("inbox.delete"), OnvoIcon.Trash, SwipeTone.Danger) {
                    onIntent(InboxRowIntent.Ask(InboxConfirmation.DeleteDirect(entry.row.peer)))
                },
            )
        }
        is InboxEntry.Group -> {
            val isMuted = row.entry.isMuted
            persistentListOf(
                SwipeAction(
                    tr(if (isMuted) "inbox.swipe.unmute" else "inbox.swipe.mute"),
                    if (isMuted) OnvoIcon.Bell else OnvoIcon.BellOff,
                ) {
                    onIntent(InboxRowIntent.SetMuted(row.entry, !isMuted))
                },
            )
        }
        is InboxEntry.Received -> {
            val question = entry.question
            persistentListOf(
                SwipeAction(
                    title = tr(if (question.isArchived) "inbox.unarchive" else "inbox.archive"),
                    icon = if (question.isArchived) OnvoIcon.Unarchive else OnvoIcon.Archive,
                ) { onIntent(InboxRowIntent.SetArchived(question, !question.isArchived)) },
                SwipeAction(tr("inbox.delete"), OnvoIcon.Trash, SwipeTone.Danger) {
                    onIntent(InboxRowIntent.Ask(InboxConfirmation.Delete(question)))
                },
            )
        }
        is InboxEntry.Answered ->
            persistentListOf(
                SwipeAction(tr("inbox.restore"), if (context.hasPlus) OnvoIcon.Undo else OnvoIcon.Lock, SwipeTone.Action) {
                    onIntent(InboxRowIntent.AskRestore(entry.question))
                },
            )
        is InboxEntry.Sent ->
            if (entry.question.isAnswered) {
                persistentListOf()
            } else {
                persistentListOf(
                    SwipeAction(tr("sent.unsend"), if (context.hasPlus) OnvoIcon.Undo else OnvoIcon.Lock, SwipeTone.Danger) {
                        onIntent(InboxRowIntent.AskUnsend(entry.question))
                    },
                )
            }
    }
}

/** The menu under a long press. TalkBack offers the same as actions of the row. */
@Composable
internal fun rowMenu(
    row: InboxRowState,
    context: InboxMenuContext,
    onIntent: (InboxRowIntent) -> Unit,
): List<MenuEntry> {
    val navigator = LocalNavigator.current
    return when (val entry = row.entry) {
        is InboxEntry.Direct ->
            chatEntries(row, onIntent) +
                MenuEntry(tr("shell.viewProfile"), OnvoIcon.Person) { navigator.open(Route.Profile(entry.row.peer.handle)) } +
                listOfNotNull(
                    MenuEntry(
                        tr("inbox.row.delete"),
                        OnvoIcon.Trash,
                        isDestructive = true,
                        startsSection = true,
                    ) {
                        onIntent(InboxRowIntent.Ask(InboxConfirmation.DeleteDirect(entry.row.peer)))
                    }.takeUnless { row.isShare },
                ) +
                MenuEntry(
                    tr("postMenu.block", "username" to entry.row.peer.username),
                    OnvoIcon.Ban,
                    isDestructive = true,
                    startsSection = row.isShare,
                ) {
                    onIntent(InboxRowIntent.Ask(InboxConfirmation.Block(entry.row.peer)))
                }
        is InboxEntry.Group -> {
            val leave =
                MenuEntry(tr("inbox.group.leave"), OnvoIcon.SignOut, isDestructive = true, startsSection = true) {
                    onIntent(InboxRowIntent.AskLeave(entry.row))
                }
            chatEntries(row, onIntent) +
                MenuEntry(tr("inbox.group.members"), OnvoIcon.People) { navigator.open(Route.GroupInfo(entry.row.groupId)) } +
                listOfNotNull(leave.takeUnless { row.isShare })
        }
        is InboxEntry.Received -> questionEntries(entry.question, context, onIntent)
        is InboxEntry.Answered -> answeredEntries(entry.question, context, onIntent)
        is InboxEntry.Sent -> sentEntries(entry.question, context, onIntent)
    }
}

@Composable
private fun chatEntries(
    row: InboxRowState,
    onIntent: (InboxRowIntent) -> Unit,
): List<MenuEntry> {
    if (row.isShare) return emptyList()
    val isMuted = row.entry.isMuted
    return buildList {
        if (row.entry.unread > 0) {
            add(MenuEntry(tr("inbox.row.markRead"), OnvoIcon.CheckDouble) { onIntent(InboxRowIntent.MarkRead(row.entry)) })
        }
        add(
            MenuEntry(tr(if (isMuted) "inbox.row.unmute" else "inbox.row.mute"), if (isMuted) OnvoIcon.Bell else OnvoIcon.BellOff) {
                onIntent(InboxRowIntent.SetMuted(row.entry, !isMuted))
            },
        )
    }
}

@Composable
private fun questionEntries(
    question: Question,
    context: InboxMenuContext,
    onIntent: (InboxRowIntent) -> Unit,
): List<MenuEntry> {
    val navigator = LocalNavigator.current
    val isArchived = question.isArchived
    return buildList {
        add(
            MenuEntry(
                tr(if (isArchived) "inbox.unarchive" else "inbox.archive"),
                if (isArchived) OnvoIcon.Unarchive else OnvoIcon.Archive,
            ) {
                onIntent(InboxRowIntent.SetArchived(question, !isArchived))
            },
        )
        senderEntry(question, context, onIntent)?.let(::add)
        add(MenuEntry(tr("inbox.report"), OnvoIcon.Flag) { navigator.present(Sheet.Report(ReportKind.Message, question.id)) })
        add(
            MenuEntry(tr("inbox.delete"), OnvoIcon.Trash, isDestructive = true, startsSection = true) {
                onIntent(InboxRowIntent.Ask(InboxConfirmation.Delete(question)))
            },
        )
    }
}

/** Blocking whoever asked. Nothing for old questions that can not be traced to anybody. */
@Composable
private fun senderEntry(
    question: Question,
    context: InboxMenuContext,
    onIntent: (InboxRowIntent) -> Unit,
): MenuEntry? {
    val author = question.author.takeUnless { question.isAnonymous }
    return when {
        question.canBlockSender -> {
            val isBlocked = question.isSenderBlocked
            MenuEntry(tr(if (isBlocked) "profile.unblock" else "profile.block"), if (isBlocked) OnvoIcon.Undo else OnvoIcon.Ban) {
                onIntent(InboxRowIntent.SetSenderBlocked(question, !isBlocked))
            }
        }
        author == null -> null
        author.id in context.blocked -> MenuEntry(tr("profile.unblock"), OnvoIcon.Undo) { onIntent(InboxRowIntent.Unblock(author)) }
        else ->
            MenuEntry(tr("postMenu.block", "username" to author.username), OnvoIcon.Ban) {
                onIntent(InboxRowIntent.Ask(InboxConfirmation.Block(author)))
            }
    }
}

@Composable
private fun answeredEntries(
    question: Question,
    context: InboxMenuContext,
    onIntent: (InboxRowIntent) -> Unit,
): List<MenuEntry> {
    val navigator = LocalNavigator.current
    return buildList {
        question.postId?.let { post ->
            add(MenuEntry(tr("sent.viewAnswer"), OnvoIcon.Reply) { navigator.open(Route.Thread(post)) })
        }
        add(
            MenuEntry(
                tr("inbox.restore"),
                if (context.hasPlus) OnvoIcon.Undo else OnvoIcon.Lock,
            ) { onIntent(InboxRowIntent.AskRestore(question)) },
        )
    }
}

@Composable
private fun sentEntries(
    question: Question,
    context: InboxMenuContext,
    onIntent: (InboxRowIntent) -> Unit,
): List<MenuEntry> {
    val navigator = LocalNavigator.current
    val post = question.postId
    if (question.isAnswered) {
        if (post == null) return emptyList()
        return listOf(MenuEntry(tr("sent.viewAnswer"), OnvoIcon.Reply) { navigator.open(Route.Thread(post)) })
    }
    return listOf(
        MenuEntry(
            tr("sent.unsend"),
            if (context.hasPlus) OnvoIcon.Undo else OnvoIcon.Lock,
        ) { onIntent(InboxRowIntent.AskUnsend(question)) },
    )
}
