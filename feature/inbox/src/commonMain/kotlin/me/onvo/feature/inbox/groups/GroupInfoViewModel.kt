package me.onvo.feature.inbox.groups

import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.isForbidden
import me.onvo.core.error.isNotFound
import me.onvo.core.result.AppResult
import me.onvo.domain.chats.ChatGroup
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatsRepository
import me.onvo.domain.chats.GroupChat
import me.onvo.domain.chats.GroupLeaving
import me.onvo.domain.chats.GroupRole
import me.onvo.domain.chats.GroupRoom
import me.onvo.domain.chats.GroupsRepository
import me.onvo.domain.live.AccountTopics
import me.onvo.domain.live.LiveUpdates
import me.onvo.domain.people.Author
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.mvi.MviViewModel

data class GroupInfoState(
    val phase: Phase = Phase.Loading,
    val group: ChatGroup? = null,
    /** The account ID of the viewer. */
    val me: String? = null,
    /** Games and rooms shared in this group, the latest first. */
    val shares: ImmutableList<GroupChat> = persistentListOf(),
    val isRefreshing: Boolean = false,
    val isLeaving: Boolean = false,
    /** Somebody who is being removed right now. */
    val leavingMembers: Set<String> = emptySet(),
    val question: Question? = null,
    val isAdding: Boolean = false,
) {
    enum class Phase {
        Loading,
        Ready,
        Failed,

        /** The viewer is not in this group any more. */
        Gone,
    }

    /** Asked before it happens. */
    sealed interface Question {
        data class Leave(
            val meaning: GroupLeaving,
        ) : Question

        data class Remove(
            val person: Author,
        ) : Question
    }

    val isOwner: Boolean get() = group?.role(me)?.canManagePeople == true
    val isFull: Boolean get() = group != null && GroupRoom.adding(group.members.size).most == 0

    /** Only the owner adds people, and only while there is room. */
    val canAdd: Boolean get() = isOwner && !isFull

    /** The owner first, then the viewer, then the others in the order of the server. */
    val members: List<Author>
        get() =
            group
                ?.run {
                    members.sortedBy {
                        if (it.id == ownerId) {
                            0
                        } else if (it.id == me) {
                            1
                        } else {
                            2
                        }
                    }
                }.orEmpty()

    fun canRemove(person: Author): Boolean = isOwner && person.id != me && person.id !in leavingMembers

    val leaving: GroupLeaving
        get() =
            when {
                group == null || group.members.none { it.id != me } -> GroupLeaving.Last
                group.role(me) == GroupRole.Owner -> GroupLeaving.Owner
                else -> GroupLeaving.Member
            }
}

sealed interface GroupInfoIntent {
    data class Visible(
        val isVisible: Boolean,
    ) : GroupInfoIntent

    data object Refresh : GroupInfoIntent

    data class SetMuted(
        val muted: Boolean,
    ) : GroupInfoIntent

    data class SetAdding(
        val isAdding: Boolean,
    ) : GroupInfoIntent

    data class OpenShare(
        val share: GroupChat,
    ) : GroupInfoIntent

    data class AskRemove(
        val person: Author,
    ) : GroupInfoIntent

    data object AskLeave : GroupInfoIntent

    data object Confirm : GroupInfoIntent

    data object Cancel : GroupInfoIntent
}

sealed interface GroupInfoEffect {
    /** The chat, at the shared game. */
    data object OpenChat : GroupInfoEffect

    data object Left : GroupInfoEffect

    data class Refused(
        val error: AppError,
    ) : GroupInfoEffect
}

/** Who is in a group, and what can be changed about it. */
class GroupInfoViewModel(
    private val id: String,
    private val groups: GroupsRepository,
    private val chats: ChatsRepository,
    private val live: LiveUpdates,
    session: SessionStore,
) : MviViewModel<GroupInfoState, GroupInfoIntent, GroupInfoEffect>(
        groups.peek(id).let { GroupInfoState(if (it == null) GroupInfoState.Phase.Loading else GroupInfoState.Phase.Ready, it) },
    ) {
    private val chat = ChatID.Group(id)
    private var visit: Job? = null

    init {
        groups
            .observe(id)
            .onEach { group ->
                if (group != null) update { copy(group = group, phase = GroupInfoState.Phase.Ready) }
            }.launchIn(viewModelScope)
        combine(session.state, chats.groupGames.state) { session, games ->
            val shares = games.items.filter { it.groupId == id && it.lastMessage?.game != null }.take(MOST_SHARES)
            update { copy(me = session.member?.id, shares = shares.toImmutableList()) }
        }.launchIn(viewModelScope)
    }

    override fun onIntent(intent: GroupInfoIntent) {
        when (intent) {
            is GroupInfoIntent.Visible -> setVisible(intent.isVisible)
            GroupInfoIntent.Refresh -> refresh()
            is GroupInfoIntent.SetMuted -> setMuted(intent.muted)
            is GroupInfoIntent.SetAdding -> update { copy(isAdding = intent.isAdding && canAdd) }
            is GroupInfoIntent.OpenShare -> {
                intent.share.lastMessage?.let { chats.openAt(chat, it.id) }
                send(GroupInfoEffect.OpenChat)
            }
            is GroupInfoIntent.AskRemove ->
                if (state.value.canRemove(intent.person)) update { copy(question = GroupInfoState.Question.Remove(intent.person)) }
            GroupInfoIntent.AskLeave -> update { copy(question = GroupInfoState.Question.Leave(leaving)) }
            GroupInfoIntent.Confirm -> confirm()
            GroupInfoIntent.Cancel -> update { copy(question = null) }
        }
    }

    private fun setVisible(isVisible: Boolean) {
        visit?.cancel()
        visit =
            if (!isVisible) {
                null
            } else {
                viewModelScope.launch {
                    launch { load() }
                    chats.groupGames.load()
                    live.changes(AccountTopics.Groups).collect { load() }
                }
            }
    }

    private fun refresh() {
        if (state.value.isRefreshing) return
        update { copy(isRefreshing = group != null, phase = if (group == null) GroupInfoState.Phase.Loading else phase) }
        viewModelScope.launch {
            chats.groupGames.refresh()
            load()
            update { copy(isRefreshing = false) }
        }
    }

    private suspend fun load() {
        when (val answer = groups.load(id)) {
            is AppResult.Success -> update { copy(group = answer.value, phase = GroupInfoState.Phase.Ready) }
            is AppResult.Failure ->
                update {
                    when {
                        // While somebody leaves, the page goes away by itself.
                        isLeaving -> this
                        answer.error.isNotFound || answer.error.isForbidden ->
                            copy(phase = GroupInfoState.Phase.Gone, group = null, question = null, isAdding = false)
                        group == null -> copy(phase = GroupInfoState.Phase.Failed)
                        else -> this
                    }
                }
        }
    }

    private fun setMuted(muted: Boolean) {
        val before = state.value.group ?: return
        update { copy(group = group?.copy(muted = muted)) }
        viewModelScope.launch {
            val answer = chats.setMuted(chat, muted)
            if (answer is AppResult.Failure) {
                update { copy(group = group?.copy(muted = before.muted)) }
                send(GroupInfoEffect.Refused(answer.error))
            }
        }
    }

    private fun confirm() {
        val question = state.value.question ?: return
        update { copy(question = null) }
        when (question) {
            is GroupInfoState.Question.Remove -> remove(question.person)
            is GroupInfoState.Question.Leave -> leave()
        }
    }

    private fun remove(person: Author) {
        update { copy(leavingMembers = leavingMembers + person.id) }
        viewModelScope.launch {
            val answer = groups.remove(id, person.id)
            if (answer is AppResult.Failure) send(GroupInfoEffect.Refused(answer.error)) else load()
            update { copy(leavingMembers = leavingMembers - person.id) }
        }
    }

    private fun leave() {
        if (state.value.isLeaving) return
        update { copy(isLeaving = true) }
        viewModelScope.launch {
            when (val answer = groups.leave(id)) {
                is AppResult.Success -> send(GroupInfoEffect.Left)
                is AppResult.Failure -> {
                    update { copy(isLeaving = false) }
                    send(GroupInfoEffect.Refused(answer.error))
                }
            }
        }
    }

    private companion object {
        const val MOST_SHARES = 6
    }
}
