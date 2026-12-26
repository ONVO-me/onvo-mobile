package me.onvo.feature.inbox.compose

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.onvo.domain.chats.ChatsRepository
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.me
import me.onvo.mvi.MviViewModel
import me.onvo.shared.people.picker.PeoplePickerModel
import me.onvo.shared.people.picker.PeoplePickerState

sealed interface NewMessageIntent {
    data object Appeared : NewMessageIntent

    data class Search(
        val text: String,
    ) : NewMessageIntent

    data object Retry : NewMessageIntent
}

/** Finds the person to write to. A tap opens the chat, and nothing is sent. */
class NewMessageViewModel(
    chats: ChatsRepository,
    people: PeopleRepository,
    private val follows: FollowsRepository,
    session: SessionStore,
) : MviViewModel<PeoplePickerState, NewMessageIntent, Nothing>(PeoplePickerState()) {
    private val picker =
        PeoplePickerModel(
            scope = viewModelScope,
            people = people,
            relationships = follows.relationships,
            me = session.me?.id,
            recent = chats.direct.state.map { list -> list.items.map { it.peer }.distinctBy { it.id } },
        )

    init {
        chats.direct.load()
        picker.state.onEach { update { it } }.launchIn(viewModelScope)
    }

    override fun onIntent(intent: NewMessageIntent) {
        when (intent) {
            NewMessageIntent.Appeared -> {
                picker.start()
                viewModelScope.launch { follows.loadBlocked() }
            }
            is NewMessageIntent.Search -> picker.search(intent.text)
            NewMessageIntent.Retry -> picker.retry()
        }
    }
}
