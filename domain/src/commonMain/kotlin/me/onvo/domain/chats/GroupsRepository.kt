package me.onvo.domain.chats

import kotlinx.coroutines.flow.Flow
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult

/**
 * Private groups of up to 32 people. Names are chosen once: the server can not rename a group or
 * give it a picture. Everybody can write; only the owner adds and removes people.
 */
interface GroupsRepository {
    fun peek(groupId: String): ChatGroup?

    /**
     * The group as any open screen last read it. Null while nothing is known, and once the viewer
     * is not in it any more.
     */
    fun observe(groupId: String): Flow<ChatGroup?>

    suspend fun load(groupId: String): AppResult<ChatGroup, AppError>

    /**
     * Makes a group and returns its ID. Do not repeat a failed attempt without the person: the
     * server can not tell a repetition from a second group.
     *
     * A refusal with status 403 or 422 means that somebody can not be added. The server does not say who.
     *
     * @param members account IDs without the viewer, two at least.
     */
    suspend fun create(
        name: String,
        members: List<String>,
    ): AppResult<String, AppError>

    /** Owners only. Refusals work as in [create]. */
    suspend fun add(
        groupId: String,
        members: List<String>,
    ): EmptyResult<AppError>

    /** Owners only. */
    suspend fun remove(
        groupId: String,
        userId: String,
    ): EmptyResult<AppError>

    /** What leaving means, to ask with the right words. */
    suspend fun leaving(groupId: String): AppResult<GroupLeaving, AppError>

    /** Leaves for good. Nothing of the group stays on this device. */
    suspend fun leave(groupId: String): EmptyResult<AppError>
}
