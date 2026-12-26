package me.onvo.data.chats

import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import me.onvo.core.error.AppError
import me.onvo.core.error.isForbidden
import me.onvo.core.error.isNotFound
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.flatMap
import me.onvo.core.result.map
import me.onvo.core.result.onFailure
import me.onvo.core.result.onSuccess
import me.onvo.core.text.trimmedTo
import me.onvo.domain.chats.ChatGroup
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.GroupLeaving
import me.onvo.domain.chats.GroupsRepository

/** Shares its state with [ChatsRepositoryImpl], so that an open chat sees who was added here. */
class GroupsRepositoryImpl(
    private val chats: ChatsRepositoryImpl,
) : GroupsRepository {
    private val login: ChatLogin get() = chats.login

    override fun peek(groupId: String): ChatGroup? = login.knownGroups.value[groupId]

    override fun observe(groupId: String): Flow<ChatGroup?> = login.knownGroups.map { it[groupId] }.distinctUntilChanged()

    override suspend fun load(groupId: String): AppResult<ChatGroup, AppError> {
        val login = login
        val chat = ChatID.Group(groupId)
        return login.api
            .page(chat, limit = 1)
            .flatMap { page -> page.group?.let { AppResult.success(it) } ?: AppResult.failure(AppError.Network.Serialization()) }
            .onSuccess(login::learned)
            .onFailure { if (it.isNotFound || it.isForbidden) login.isGone(chat) }
    }

    override suspend fun create(
        name: String,
        members: List<String>,
    ): AppResult<String, AppError> {
        val login = login
        return login.api.createGroup(name.trimmedTo(ChatGroup.MAX_NAME_LENGTH), members.distinct()).onSuccess { login.groups.refresh() }
    }

    override suspend fun add(
        groupId: String,
        members: List<String>,
    ): EmptyResult<AppError> {
        val result = login.api.addMembers(groupId, members.distinct())
        // The answer does not name them. It can also be that somebody else is the owner by now.
        if (result is AppResult.Success || (result as? AppResult.Failure)?.error?.isForbidden == true) load(groupId)
        return result
    }

    override suspend fun remove(
        groupId: String,
        userId: String,
    ): EmptyResult<AppError> {
        val login = login
        val result = login.api.removeMember(groupId, userId)
        if (result is AppResult.Success) {
            peek(groupId)?.let { group -> login.learned(group.copy(members = group.members.filter { it.id != userId }.toImmutableList())) }
        }
        load(groupId)
        return result
    }

    override suspend fun leaving(groupId: String): AppResult<GroupLeaving, AppError> = load(groupId).map { group ->
        val me = login.login.account
        when {
            group.members.none { it.id != me } -> GroupLeaving.Last
            group.ownerId == me -> GroupLeaving.Owner
            else -> GroupLeaving.Member
        }
    }

    override suspend fun leave(groupId: String): EmptyResult<AppError> {
        val login = login
        val account = login.login.account ?: return AppResult.failure(AppError.Auth.SessionExpired())
        return login.leave(groupId, account)
    }
}
