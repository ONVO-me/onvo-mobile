package me.onvo.feature.inbox.shelf

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import me.onvo.domain.chats.ChatsRepository
import me.onvo.domain.chats.GroupsRepository
import me.onvo.domain.chats.Inbox
import me.onvo.domain.chats.InboxPlace
import me.onvo.domain.live.LiveUpdates
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.questions.QuestionShelf
import me.onvo.domain.questions.QuestionsRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.feature.inbox.list.InboxConfirmation
import me.onvo.feature.inbox.list.InboxListReader
import me.onvo.feature.inbox.list.InboxListState
import me.onvo.feature.inbox.list.InboxRowActions
import me.onvo.feature.inbox.list.InboxRowEffect
import me.onvo.feature.inbox.list.InboxRowIntent
import me.onvo.feature.inbox.list.rows
import me.onvo.mvi.MviViewModel

data class ShelfState(
    val shelf: QuestionShelf,
    val list: InboxListState = InboxListState(),
    val blocked: Set<String> = emptySet(),
    val hasPlus: Boolean = false,
    val confirmation: InboxConfirmation? = null,
)

sealed interface ShelfIntent {
    data class Visible(
        val isVisible: Boolean,
    ) : ShelfIntent

    data object Refresh : ShelfIntent

    data object Retry : ShelfIntent

    data object LoadMore : ShelfIntent

    data class Row(
        val intent: InboxRowIntent,
    ) : ShelfIntent
}

/** Archived questions, or the ones this person asked. */
class ShelfViewModel(
    shelf: QuestionShelf,
    chats: ChatsRepository,
    groups: GroupsRepository,
    questions: QuestionsRepository,
    follows: FollowsRepository,
    session: SessionStore,
    live: LiveUpdates,
) : MviViewModel<ShelfState, ShelfIntent, InboxRowEffect>(ShelfState(shelf)) {
    private val place = InboxPlace.Folder(shelf)
    private val inbox = Inbox(chats, questions, live)
    private val reader = InboxListReader(viewModelScope, inbox) { place }
    private val actions = InboxRowActions(viewModelScope, chats, groups, questions, follows, session, ::send)

    init {
        combine(inbox.rows(place), chats.outbox.state, reader.activity) { all, outbox, activity ->
            update { copy(list = reader.state(all, all.entries.rows(outbox, me = null), activity)) }
        }.launchIn(viewModelScope)
        combine(session.state, follows.relationships, actions.confirmation) { session, relationships, confirmation ->
            update {
                copy(
                    blocked = relationships.blocked,
                    hasPlus = session.member?.permissions?.isPlus == true,
                    confirmation = confirmation,
                )
            }
        }.launchIn(viewModelScope)
    }

    override fun onIntent(intent: ShelfIntent) = when (intent) {
        is ShelfIntent.Visible -> reader.setVisible(intent.isVisible)
        ShelfIntent.Refresh -> reader.refresh()
        ShelfIntent.Retry -> reader.retry()
        ShelfIntent.LoadMore -> reader.loadMore()
        is ShelfIntent.Row -> actions.onIntent(intent.intent)
    }
}
