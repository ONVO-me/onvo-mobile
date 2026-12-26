package me.onvo.feature.inbox.groups

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.isForbidden
import me.onvo.core.error.status
import me.onvo.core.format.clippedTo
import me.onvo.core.format.fits
import me.onvo.core.result.AppResult
import me.onvo.domain.chats.ChatGroup
import me.onvo.domain.chats.ChatsRepository
import me.onvo.domain.chats.GroupRoom
import me.onvo.domain.chats.GroupsRepository
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.me
import me.onvo.mvi.MviViewModel
import me.onvo.shared.people.picker.PeoplePickerModel
import me.onvo.shared.people.picker.PeoplePickerState

data class GroupEditorState(
    /** Makes a group. Otherwise people are added to one. */
    val isNew: Boolean,
    val room: GroupRoom,
    val name: String = "",
    val people: PeoplePickerState = PeoplePickerState(),
    val isSending: Boolean = false,
    /** Somebody can not be added. The server does not say who. */
    val wasRefused: Boolean = false,
) {
    val isReady: Boolean
        get() = room.fits(people.picked.size) && !isSending && (!isNew || name.fits(ChatGroup.MAX_NAME_LENGTH))
}

sealed interface GroupEditorIntent {
    data object Appeared : GroupEditorIntent

    data class Name(
        val text: String,
    ) : GroupEditorIntent

    data class Search(
        val text: String,
    ) : GroupEditorIntent

    data class Toggle(
        val person: Author,
    ) : GroupEditorIntent

    data object RetryPeople : GroupEditorIntent

    data object Send : GroupEditorIntent
}

sealed interface GroupEditorEffect {
    data class Created(
        val groupId: String,
    ) : GroupEditorEffect

    data object Added : GroupEditorEffect

    data class Failed(
        val error: AppError,
    ) : GroupEditorEffect
}

/**
 * A group while its name and people are chosen.
 *
 * @param groupId the group that gets new people, or null for a new one.
 */
class GroupEditorViewModel(
    private val groupId: String?,
    private val saved: SavedStateHandle,
    private val groups: GroupsRepository,
    chats: ChatsRepository,
    people: PeopleRepository,
    private val follows: FollowsRepository,
    session: SessionStore,
) : MviViewModel<GroupEditorState, GroupEditorIntent, GroupEditorEffect>(
        GroupEditorState(isNew = groupId == null, room = room(groupId?.let(groups::peek)), name = saved.get<String>(NAME).orEmpty()),
    ) {
    private val picker =
        PeoplePickerModel(
            scope = viewModelScope,
            people = people,
            relationships = follows.relationships,
            me = session.me?.id,
            recent = chats.direct.state.map { list -> list.items.map { it.peer }.distinctBy { it.id } },
            hidden =
                groupId
                    ?.let(groups::peek)
                    ?.members
                    .orEmpty()
                    .mapTo(HashSet()) { it.id },
            limit = state.value.room.most,
        )

    init {
        chats.direct.load()
        picker.state.onEach { update { copy(people = it) } }.launchIn(viewModelScope)
    }

    override fun onIntent(intent: GroupEditorIntent) {
        if (state.value.isSending) return
        when (intent) {
            GroupEditorIntent.Appeared -> {
                picker.start()
                viewModelScope.launch { follows.loadBlocked() }
            }
            is GroupEditorIntent.Name -> {
                val name = intent.text.replace('\n', ' ').clippedTo(ChatGroup.MAX_NAME_LENGTH)
                saved[NAME] = name
                update { copy(name = name, wasRefused = false) }
            }
            is GroupEditorIntent.Search -> picker.search(intent.text)
            is GroupEditorIntent.Toggle -> toggle(intent.person)
            GroupEditorIntent.RetryPeople -> picker.retry()
            GroupEditorIntent.Send -> submit()
        }
    }

    private fun toggle(person: Author) {
        val isNewPick = !picker.state.value.isPicked(person)
        picker.toggle(person)
        update { copy(wasRefused = false) }
        // The next name can be typed at once.
        if (isNewPick &&
            picker.state.value.query
                .isNotEmpty()
        ) {
            picker.search("")
        }
    }

    /**
     * Sends once. A second try has to come from a person, because the server can not tell a
     * repetition from a second group.
     */
    private fun submit() {
        val now = state.value
        if (!now.isReady) return
        update { copy(isSending = true, wasRefused = false) }
        viewModelScope.launch {
            val members = now.people.picked.map { it.id }
            val answer = if (groupId == null) groups.create(now.name.trim(), members) else groups.add(groupId, members)
            update { copy(isSending = false) }
            when (answer) {
                is AppResult.Success ->
                    send(
                        if (groupId ==
                            null
                        ) {
                            GroupEditorEffect.Created(answer.value.toString())
                        } else {
                            GroupEditorEffect.Added
                        },
                    )
                is AppResult.Failure ->
                    if (answer.error.isRefusal) {
                        update {
                            copy(
                                wasRefused = true,
                            )
                        }
                    } else {
                        send(GroupEditorEffect.Failed(answer.error))
                    }
            }
        }
    }

    private val AppError.isRefusal get() =
        this is AppError.Auth.AccountLocked ||
            this is AppError.Validation ||
            isForbidden ||
            status == 422

    private companion object {
        const val NAME = "group.name"

        fun room(group: ChatGroup?) = if (group == null) GroupRoom.New else GroupRoom.adding(group.members.size)
    }
}
