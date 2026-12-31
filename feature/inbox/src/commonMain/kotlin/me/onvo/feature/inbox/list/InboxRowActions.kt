package me.onvo.feature.inbox.list

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.chats.ChatsRepository
import me.onvo.domain.chats.GroupChat
import me.onvo.domain.chats.GroupsRepository
import me.onvo.domain.chats.InboxEntry
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.questions.Question
import me.onvo.domain.questions.QuestionsRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.shared.people.handle

/**
 * Carries out what somebody does to a row, for the inbox and its shelves. The repositories show
 * every change at once and take it back when the server refuses.
 */
class InboxRowActions(
    private val scope: CoroutineScope,
    private val chats: ChatsRepository,
    private val groups: GroupsRepository,
    private val questions: QuestionsRepository,
    private val follows: FollowsRepository,
    private val session: SessionStore,
    private val send: (InboxRowEffect) -> Unit,
) {
    private val asked = MutableStateFlow<InboxConfirmation?>(null)
    val confirmation: StateFlow<InboxConfirmation?> = asked.asStateFlow()

    fun onIntent(intent: InboxRowIntent) {
        when (intent) {
            is InboxRowIntent.Open -> open(intent.row)
            is InboxRowIntent.SetMuted -> setMuted(intent.entry, intent.muted)
            is InboxRowIntent.MarkRead -> intent.entry.chat?.let { chat -> attempt { chats.markRead(chat) } }
            is InboxRowIntent.SetArchived -> setArchived(intent.question, intent.archived)
            is InboxRowIntent.SetSenderBlocked ->
                attempt({ send(InboxRowEffect.SenderBlocked(intent.blocked)) }) {
                    questions.setSenderBlocked(intent.question.id, intent.blocked)
                }
            is InboxRowIntent.Unblock -> attempt { follows.setBlocked(intent.person.id, block = false) }
            is InboxRowIntent.AskUnsend ->
                if (session.state.value.member
                        ?.permissions
                        ?.isPlus == true
                ) {
                    asked.value = InboxConfirmation.Unsend(intent.question)
                } else {
                    send(InboxRowEffect.OpenPlans)
                }
            is InboxRowIntent.AskRestore ->
                if (session.state.value.member
                        ?.permissions
                        ?.isPlus == true
                ) {
                    asked.value = InboxConfirmation.Restore(intent.question)
                } else {
                    send(InboxRowEffect.OpenRestorePlans)
                }
            is InboxRowIntent.AskLeave -> askLeave(intent.group)
            is InboxRowIntent.Ask -> asked.value = intent.about
            InboxRowIntent.Confirm -> confirm()
            InboxRowIntent.Cancel -> asked.value = null
        }
    }

    private fun open(row: InboxRowState) {
        val entry = row.entry
        if (row.isShare) {
            // Opens at the shared game instead of the end of the chat.
            val message =
                when (entry) {
                    is InboxEntry.Direct -> entry.row.lastMessage
                    is InboxEntry.Group -> entry.row.lastMessage
                    is InboxEntry.Received, is InboxEntry.Answered, is InboxEntry.Sent -> null
                }
            val chat = entry.chat
            if (chat != null && message != null) chats.openAt(chat, message.id)
        }
        send(
            when (entry) {
                is InboxEntry.Direct -> InboxRowEffect.OpenDirect(entry.row.peer.handle)
                is InboxEntry.Group -> InboxRowEffect.OpenGroup(entry.row.groupId)
                is InboxEntry.Received -> InboxRowEffect.OpenQuestion(entry.question.id)
                is InboxEntry.Answered -> InboxRowEffect.OpenQuestion(entry.question.id)
                is InboxEntry.Sent -> InboxRowEffect.OpenQuestion(entry.question.id)
            },
        )
    }

    private fun setMuted(
        entry: InboxEntry,
        muted: Boolean,
    ) {
        val chat = entry.chat ?: return
        attempt({ send(InboxRowEffect.Muted(entry, muted)) }) { chats.setMuted(chat, muted) }
    }

    private fun setArchived(
        question: Question,
        archived: Boolean,
    ) = attempt({ if (archived) send(InboxRowEffect.Archived(question)) }) { questions.setArchived(question.id, archived) }

    private fun askLeave(group: GroupChat) {
        scope.launch {
            when (val answer = groups.leaving(group.groupId)) {
                is AppResult.Success -> asked.value = InboxConfirmation.Leave(group, answer.value)
                is AppResult.Failure -> send(InboxRowEffect.Refused(answer.error))
            }
        }
    }

    private fun confirm() {
        val confirmed = asked.value ?: return
        asked.value = null
        when (confirmed) {
            is InboxConfirmation.Delete -> attempt { questions.delete(confirmed.question.id) }
            is InboxConfirmation.Unsend -> attempt({ send(InboxRowEffect.Unsent) }) { questions.unsend(confirmed.question.id) }
            is InboxConfirmation.Leave -> attempt { groups.leave(confirmed.group.groupId) }
            is InboxConfirmation.Block -> block(confirmed.person)
            is InboxConfirmation.DeleteDirect -> attempt { chats.deleteDirect(confirmed.person.id) }
            is InboxConfirmation.Restore -> attempt({ send(InboxRowEffect.Restored) }) { questions.restore(confirmed.question.id) }
        }
    }

    private fun block(person: Author) =
        attempt({ send(InboxRowEffect.PersonBlocked(person.username)) }) { follows.setBlocked(person.id, block = true) }

    /** Changes show at once. By the time one is refused, its row is back. */
    private fun attempt(
        onDone: () -> Unit = {},
        change: suspend () -> AppResult<*, AppError>,
    ) {
        scope.launch {
            when (val answer = change()) {
                is AppResult.Success -> onDone()
                is AppResult.Failure -> send(InboxRowEffect.Refused(answer.error))
            }
        }
    }
}
