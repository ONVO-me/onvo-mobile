package me.onvo.domain.chats

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
    /** Unaccepted direct message requests (`GET dms?filter=requests`). */
    val requests: PagedList<DirectChat> get() = direct
    val groups: PagedList<GroupChat>

    /** Counts of unaccepted DM requests (`GET dms?limit=1` -> `requests`). */
    val requestCount: StateFlow<RequestCount> get() = MutableStateFlow(RequestCount())

    /** Cached server chat theme catalog (`GET chat-themes`). */
    val themes: StateFlow<ChatSkinList> get() = MutableStateFlow(ChatSkinList())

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

    /** Changes the theme or custom photo wallpaper of a direct or group chat (`PUT dms|groups/{id}/theme`). */
    suspend fun setLook(
        chat: ChatID,
        theme: String?,
        photo: ChatPhotoUpload? = null,
    ): AppResult<ChatDress, AppError> = AppResult.failure(AppError.Unknown())

    /** Loads the server chat theme catalog (cached; forces early refresh if [forTheme] is missing). */
    suspend fun loadThemes(forTheme: String? = null) = Unit

    /** Refreshes the DM request badge count (`GET dms?limit=1`). */
    suspend fun loadRequests() = Unit

    /** Accepts a DM request from [userId] (`POST dms/{user}/accept`). */
    suspend fun acceptDirect(userId: String): EmptyResult<AppError> = AppResult.failure(AppError.Unknown())

    /** Stores a picked photo locally (EXIF-stripped JPEG <= 2048px, 6 MiB) for optimistic DM sending. */
    suspend fun keepPicture(
        bytes: ByteArray,
        width: Int,
        height: Int,
    ): QueuedPicture? = null

    /** Reads local bytes for a queued/optimistic chat photo filename. */
    suspend fun pictureBytes(file: String): ByteArray? = null

    /** Deletes a local queued chat photo when removed from a draft. */
    suspend fun removePicture(file: String) = Unit

    /** Deletes a direct conversation for the current user (`DELETE dms/{user}`). */
    suspend fun deleteDirect(user: String): EmptyResult<AppError> = AppResult.failure(AppError.Unknown())

    /** Tagged conversation counts (`GET dms/tags`). */
    suspend fun tags(): AppResult<List<MessageTagCount>, AppError> = AppResult.success(emptyList())

    /** Maker feedback threads for one game (`GET dms?filter=feedback&game=...`). */
    fun feedback(gameId: String): me.onvo.core.paging.PageSource<DirectChat>? = null
}
