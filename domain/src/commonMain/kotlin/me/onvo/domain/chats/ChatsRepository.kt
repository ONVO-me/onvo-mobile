package me.onvo.domain.chats

import kotlinx.coroutines.CoroutineScope
import me.onvo.core.error.AppError
import me.onvo.core.paging.PagedList
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.people.Author

/**
 * Direct chats and groups of the signed-in account. All screens share the lists here, so a chat
 * that was read, muted or left is so everywhere. [Inbox] puts them together with the questions.
 *
 * Lists and open chats belong to one login. Ask for them again after another account signed in.
 * The numbers of the badges are in `AccountBadges`. Everything is meant for the main thread.
 */
interface ChatsRepository {
    /** One row per person, the latest first. */
    val direct: PagedList<DirectChat>
    val groups: PagedList<GroupChat>

    /** Every message with a game, so one chat can fill several rows. */
    val directGames: PagedList<DirectChat>
    val groupGames: PagedList<GroupChat>

    val outbox: ChatOutbox

    /**
     * An open chat that lives as long as [scope], normally `viewModelScope`.
     *
     * @param person the other side of a direct chat, when the caller has it, for the first frame.
     */
    fun open(
        chat: ChatID,
        scope: CoroutineScope,
        person: Author? = null,
    ): ChatThread

    /** Call it before opening a chat that should start at a certain message, such as a shared game. */
    fun openAt(
        chat: ChatID,
        messageId: String,
    )

    suspend fun setMuted(
        chat: ChatID,
        muted: Boolean,
    ): EmptyResult<AppError>

    /**
     * Marks a row as read without opening the chat. The other person sees it, so this only
     * follows a deliberate tap.
     */
    suspend fun markRead(chat: ChatID): EmptyResult<AppError>

    /** The row of one shared game, for a push about an invitation. The value is null when it is gone. */
    suspend fun directShare(messageId: String): AppResult<DirectChat?, AppError>

    suspend fun groupShare(messageId: String): AppResult<GroupChat?, AppError>

    /** People of the direct chats, the latest first and each one once. */
    fun recentPeople(): List<Author>
}
