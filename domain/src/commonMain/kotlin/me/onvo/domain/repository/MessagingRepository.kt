package me.onvo.domain.repository

import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.common.PageCursor
import me.onvo.domain.common.PagedResult
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.messaging.InboxBucket
import me.onvo.domain.feature.messaging.InboxRules
import me.onvo.domain.feature.messaging.InboxTab
import me.onvo.domain.feature.messaging.Message

interface MessagingRepository {
    suspend fun fetchInboxMessage(id: String): AppResult<me.onvo.domain.feature.messaging.Conversation?, AppError> =
        AppResult.failure(AppError.Network.ClientError(501, "Exact inbox message unavailable"))

    suspend fun sendQuestion(recipient: String, content: PostContent, anonymous: Boolean = true,
        attachment: me.onvo.domain.feature.media.UploadedMedia? = null): EmptyResult<AppError> =
        if (attachment == null) sendDirectMessage(recipient, content, anonymous)
        else AppResult.failure(AppError.Network.ClientError(501, "Media question unavailable"))
    suspend fun answerQuestion(
        messageId: String,
        content: PostContent,
        attachment: me.onvo.domain.feature.media.UploadedMedia? = null,
    ): AppResult<me.onvo.domain.feature.feed.Post, AppError> =
        AppResult.failure(AppError.Network.ClientError(501, "Answer unavailable"))

    suspend fun answerQuestion(
        messageId: String,
        content: PostContent,
        attachment: me.onvo.domain.feature.media.UploadedMedia? = null,
        catalog: CatalogItem?,
    ): AppResult<me.onvo.domain.feature.feed.Post, AppError> =
        answerQuestion(messageId, content, attachment)
    suspend fun createComment(postId: String, parentMessageId: String? = null, content: PostContent, anonymous: Boolean = false,
        attachment: me.onvo.domain.feature.media.UploadedMedia? = null): AppResult<me.onvo.domain.feature.feed.Post, AppError> =
        AppResult.failure(AppError.Network.ClientError(501, "Comment unavailable"))

    suspend fun fetchInbox(
        tab: InboxTab,
        cursor: PageCursor,
    ): AppResult<InboxBucket, AppError>

    /** Acknowledge only inbound questions actually visible to the recipient. */
    suspend fun markSeen(ids: List<String>): EmptyResult<AppError> =
        AppResult.failure(AppError.Network.ClientError(501, "Read receipts unavailable"))

    suspend fun fetchConversation(
        id: String,
        cursor: PageCursor,
    ): AppResult<PagedResult<Message>, AppError>

    suspend fun sendDirectMessage(
        toUserId: String,
        content: PostContent,
        anonymous: Boolean = false,
    ): EmptyResult<AppError>

    /**
     * Post a public reply within a thread (RN `POST /v2/message/post`,
     * `hooks/GlobalReply.js#sendReply`). [messageId] is the parent message being
     * replied to (wire `id`); [threadId] is the root post id (wire `post`) which
     * the backend validates against the parent. [anonymous] sends it as a guest
     * (`is_anon`).
     */
    suspend fun replyToPost(
        messageId: String,
        threadId: String?,
        content: PostContent,
        anonymous: Boolean = false,
    ): EmptyResult<AppError>

    suspend fun archive(conversationId: String): EmptyResult<AppError>

    suspend fun unarchive(conversationId: String): EmptyResult<AppError>

    suspend fun mute(conversationId: String): EmptyResult<AppError>

    suspend fun unmute(conversationId: String): EmptyResult<AppError>

    suspend fun deleteConversation(conversationId: String): EmptyResult<AppError>

    suspend fun fetchInboxRules(): AppResult<InboxRules, AppError>

    suspend fun updateInboxRules(rules: InboxRules): EmptyResult<AppError>
}
