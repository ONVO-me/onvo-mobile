package me.onvo.domain.repository

import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.common.PageCursor
import me.onvo.domain.common.PagedResult
import me.onvo.domain.feature.messaging.Message

data class DirectConversation(
    val userId: String,
    val username: String,
    val displayName: String,
    val avatarUrl: String?,
    val lastMessage: Message,
    val unread: Boolean,
    val unreadCount: Int = if (unread) 1 else 0,
    val peerIsVerified: Boolean = false,
)

/** Optional media payload attached to a direct message (`POST /v3/dms`). */
data class DmMediaAttachment(
    val mediaType: String? = null,
    val mediaUrl: String? = null,
    /** Optional raw JSON object/value string for structured `media` references. */
    val mediaJson: String? = null,
)

/** Private chat is separate from questions, which can later be answered publicly. */
interface DirectMessagesRepository {
    suspend fun conversations(cursor: PageCursor): AppResult<PagedResult<DirectConversation>, AppError>
    suspend fun fetchConversation(id: String, cursor: PageCursor): AppResult<PagedResult<Message>, AppError>
    suspend fun sendPrivateMessage(peerId: String, text: String): AppResult<String, AppError>
    suspend fun sendPrivateMessage(
        peerId: String,
        text: String?,
        media: DmMediaAttachment?,
    ): AppResult<String, AppError> = sendPrivateMessage(peerId, text.orEmpty())
    suspend fun readConversation(peerId: String): EmptyResult<AppError>
    suspend fun unreadCount(): AppResult<Int, AppError> = AppResult.success(0)
}
