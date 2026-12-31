package me.onvo.data.chats

import io.ktor.http.HttpMethod
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import me.onvo.core.error.AppError
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.map
import me.onvo.data.api.Api
import me.onvo.data.api.ApiRequest
import me.onvo.data.api.jsonBody
import me.onvo.data.posts.body
import me.onvo.data.session.withNumber
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import me.onvo.domain.chats.ChatChange
import me.onvo.domain.chats.ChatDress
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatPage
import me.onvo.domain.chats.ChatPhotoUpload
import me.onvo.domain.chats.ChatSkinList
import me.onvo.domain.chats.DirectChat
import me.onvo.domain.chats.GroupChat
import me.onvo.domain.chats.MessageTagCount
import me.onvo.domain.chats.OutboxMessage
import me.onvo.domain.chats.RequestCount

/** The routes below `dms` and `groups`. Most work the same in both, and nothing above this has to know which one it is. */
internal class ChatsApi(
    private val api: Api,
) {
    private val ChatID.path: String
        get() =
            when (this) {
                is ChatID.Direct -> "dms/$userId"
                is ChatID.Group -> "groups/$groupId"
            }

    // Lists

    fun direct(onlyGames: Boolean = false): PageSource<DirectChat> = api.page({ list("dms", onlyGames, it) }) { it.directChat() }

    fun requests(): PageSource<DirectChat> = api.page({ cursor ->
        ApiRequest.get("dms", "cursor" to cursor, "limit" to LIST_PAGE, "filter" to "requests")
    }) { it.directChat() }

    suspend fun requestCount(): AppResult<RequestCount, AppError> =
        api.get("dms", "limit" to 1) { it.row("requests")?.requestCount() ?: RequestCount() }

    suspend fun acceptDirect(userId: String): EmptyResult<AppError> = api.post("dms/$userId/accept")

    suspend fun chatThemes(): AppResult<ChatSkinList, AppError> = api.get("chat-themes") { it.chatSkinList() }

    fun groups(onlyGames: Boolean = false): PageSource<GroupChat> = api.page({ list("groups", onlyGames, it) }) { it.groupChat() }

    private fun list(
        path: String,
        onlyGames: Boolean,
        cursor: String?,
    ) = ApiRequest.get(
        path,
        "cursor" to cursor,
        "limit" to LIST_PAGE,
        "filter" to "games".takeIf { onlyGames },
        cached = cursor == null,
    )

    suspend fun directShare(messageId: String): AppResult<DirectChat?, AppError> =
        api.list("dms", "filter" to "games", "message_id" to messageId) { it.directChat() }.map { it.firstOrNull() }

    suspend fun groupShare(messageId: String): AppResult<GroupChat?, AppError> =
        api.list("groups", "filter" to "games", "message_id" to messageId) { it.groupChat() }.map { it.firstOrNull() }

    suspend fun tags(): AppResult<ImmutableList<MessageTagCount>, AppError> =
        api.list("dms/tags") { it.messageTagCount() }.map { it.toImmutableList() }

    fun feedback(game: String): PageSource<DirectChat> = api.page({ cursor ->
        ApiRequest.get("dms", "cursor" to cursor, "limit" to LIST_PAGE, "filter" to "feedback", "game" to game)
    }) { it.directChat() }

    suspend fun deleteDirect(userId: String): EmptyResult<AppError> = api.delete("dms/$userId")

    // One chat

    private fun thread(
        chat: ChatID,
        cursor: String? = null,
        anchor: String? = null,
        limit: Int = THREAD_PAGE,
    ) = ApiRequest.get(
        if (chat is ChatID.Group) chat.path + "/messages" else chat.path,
        "cursor" to cursor,
        "anchor" to anchor,
        "limit" to limit,
        cached = cursor == null && anchor == null && limit == THREAD_PAGE,
    )

    /**
     * Newest first. With [anchor] the page starts at that message and goes back in time, so newer
     * messages are missing. Never a saved copy, because receipts and lost messages are decided by it.
     */
    suspend fun page(
        chat: ChatID,
        cursor: String? = null,
        anchor: String? = null,
        limit: Int = THREAD_PAGE,
    ): AppResult<ChatPage, AppError> =
        api.fresh(thread(chat, cursor, anchor, limit)) { if (chat.isGroup) it.groupPage() else it.directPage() }

    /** The chat as it was the last time. */
    suspend fun saved(chat: ChatID): ChatPage? = api.cached(thread(chat)) { if (chat.isGroup) it.groupPage() else it.directPage() }

    // Messages

    /**
     * The ID of the message, "0" when the server dropped it. A repetition has to send the same body
     * under the same ID: the server then answers with the message it has.
     *
     * @param storyId answers this story in private.
     */
    suspend fun send(
        message: OutboxMessage,
        storyId: String? = null,
    ): AppResult<String, AppError> {
        val pic = message.picture
        val imageBody =
            pic?.uploadId?.let { uploadId ->
                jsonBody(
                    "upload_id" to uploadId,
                    "width" to pic.width.coerceIn(1, 20_000),
                    "height" to pic.height.coerceIn(1, 20_000),
                )
            }
        val content =
            arrayOf(
                "client_id" to message.id,
                "body" to message.body,
                // A quoted message that only exists here has no number, and means nothing to the server.
                "reply_to" to message.reply?.id?.toLongOrNull(),
                "media" to message.game?.share?.body(),
                "image" to imageBody,
            )
        return when (val chat = message.chat) {
            is ChatID.Direct ->
                withNumber(chat.userId) { peer ->
                    api.post("dms", jsonBody(*content, "recipient_id" to peer, "story_id" to storyId?.toLongOrNull())) { it.id("id") }
                }

            is ChatID.Group -> api.post(chat.path + "/messages", jsonBody(*content)) { it.id("id") }
        }
    }

    /** @param change a reaction is the one to have now, null for none. */
    suspend fun change(
        chat: ChatID,
        messageId: String,
        change: ChatChange,
    ): EmptyResult<AppError> {
        val path = "${chat.path}/messages/$messageId"
        return when (change) {
            // The server asks for an explicit null.
            is ChatChange.React -> api.put("$path/reaction", jsonBody("emoji" to (change.emoji?.let(::JsonPrimitive) ?: JsonNull)))
            is ChatChange.Edit -> api.patch(path, jsonBody("body" to change.text))
            ChatChange.Unsend -> api.delete(path)
        }
    }

    /** [messageId] is the newest message that was on screen. */
    suspend fun markRead(
        chat: ChatID,
        messageId: String,
    ): EmptyResult<AppError> = when (chat) {
        is ChatID.Direct ->
            api.send(ApiRequest(HttpMethod.Post, chat.path + "/read", listOf("through" to messageId), isRepeatable = true))
        is ChatID.Group ->
            withNumber(messageId) {
                api.send(ApiRequest(HttpMethod.Post, chat.path + "/read", body = jsonBody("through" to it), isRepeatable = true))
            }
    }

    suspend fun setMuted(
        chat: ChatID,
        muted: Boolean,
    ): EmptyResult<AppError> = api.put(chat.path + "/mute", jsonBody("muted" to muted))

    suspend fun setLook(
        chat: ChatID,
        theme: String?,
        photo: ChatPhotoUpload? = null,
    ): AppResult<ChatDress, AppError> {
        val photoBody =
            photo?.let {
                jsonBody(
                    "upload_id" to it.uploadId,
                    "width" to it.width.coerceIn(1, 20_000),
                    "height" to it.height.coerceIn(1, 20_000),
                )
            }
        val themeValue = if (photo != null || theme == null) JsonNull else JsonPrimitive(theme)
        val body =
            if (photoBody != null) {
                jsonBody("theme" to themeValue, "photo" to photoBody)
            } else {
                jsonBody("theme" to themeValue)
            }
        return api.put(chat.path + "/theme", body) { it.chatDress() }
    }

    // Groups

    suspend fun createGroup(
        name: String,
        members: List<String>,
    ): AppResult<String, AppError> = withNumbers(members) { ids ->
        api.post("groups", jsonBody("name" to name, "members" to ids)) { it.id("id") }
    }

    suspend fun addMembers(
        groupId: String,
        members: List<String>,
    ): EmptyResult<AppError> = withNumbers(members) { ids ->
        api.post(ChatID.Group(groupId).path + "/members", jsonBody("members" to ids))
    }

    suspend fun removeMember(
        groupId: String,
        userId: String,
    ): EmptyResult<AppError> = api.delete(ChatID.Group(groupId).path + "/members/$userId")

    /** A wrong ID must not cost only one person without a word. */
    private inline fun <T> withNumbers(
        ids: List<String>,
        send: (List<Long>) -> AppResult<T, AppError>,
    ): AppResult<T, AppError> {
        val numbers = ids.map { it.toLongOrNull() ?: return AppResult.failure(AppError.Local.NotFound(it)) }
        return send(numbers)
    }

    companion object {
        const val LIST_PAGE = 30
        const val THREAD_PAGE = 30

        /** The largest page that both kinds of chats answer. */
        const val LARGE_PAGE = 50
    }
}
