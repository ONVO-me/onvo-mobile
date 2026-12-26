package me.onvo.data.chats

import kotlinx.collections.immutable.toImmutableList
import me.onvo.data.api.JsonRow
import me.onvo.data.people.author
import me.onvo.data.posts.gameCard
import me.onvo.domain.chats.ChatGroup
import me.onvo.domain.chats.ChatMention
import me.onvo.domain.chats.ChatMessage
import me.onvo.domain.chats.ChatPage
import me.onvo.domain.chats.ChatQuote
import me.onvo.domain.chats.ChatReaction
import me.onvo.domain.chats.ChatRestriction
import me.onvo.domain.chats.DirectChat
import me.onvo.domain.chats.DirectChatState
import me.onvo.domain.chats.GroupChat

/** A row of `GET dms`. */
internal fun JsonRow.directChat(): DirectChat = DirectChat(
    peer = row("peer")?.author() ?: missing("peer"),
    lastMessage = row("last_message")?.chatMessage() ?: missing("last_message"),
    unread = int("unread") ?: 0,
    muted = flag("muted", or = false),
)

/** A row of `GET groups`. */
internal fun JsonRow.groupChat(): GroupChat = GroupChat(
    groupId = id("id") ?: missing("id"),
    name = string("name").orEmpty(),
    muted = flag("muted", or = false),
    unread = int("unread") ?: 0,
    count = int("count") ?: 0,
    avatarUrls = texts("avatar_urls").toImmutableList(),
    mentionId = id("mention_id"),
    sender = text("sender"),
    updatedAt = date("updated_at"),
    lastMessage = row("last_message")?.let { message -> optional { message.chatMessage() } },
)

/** `GET dms/:user`. The state of the chat is only on the page without a cursor. */
internal fun JsonRow.directPage(): ChatPage {
    if ("items" !in this) missing("items")
    val revision = id("revision")
    return ChatPage(
        items = list("items") { it.chatMessage() }.toImmutableList(),
        cursor = id("next_cursor"),
        hasMore = flag("has_more", or = false),
        revision = revision,
        direct =
            revision?.let {
                DirectChatState(
                    muted = flag("muted", or = false),
                    restriction = if ("restriction" in this) enum<ChatRestriction>("restriction") ?: ChatRestriction.Other else null,
                    // The server says that the account is gone by leaving the field out.
                    peerUnavailable = "restriction" !in json,
                )
            },
    )
}

/** `GET groups/:id/messages`. */
internal fun JsonRow.groupPage(): ChatPage {
    if ("items" !in this) missing("items")
    return ChatPage(
        items = list("items") { it.chatMessage() }.toImmutableList(),
        cursor = id("next_cursor"),
        hasMore = flag("has_more", or = false),
        revision = id("revision").orEmpty(),
        group = row("group")?.chatGroup() ?: missing("group"),
    )
}

private fun JsonRow.chatGroup() = ChatGroup(
    id = id("id") ?: missing("id"),
    name = string("name").orEmpty(),
    muted = flag("muted", or = false),
    ownerId = id("owner_id") ?: missing("owner_id"),
    members = list("members") { it.author() }.toImmutableList(),
)

internal fun JsonRow.chatMessage(): ChatMessage {
    val isStoryReply = string("media_type") == "story"
    // Old direct messages hold any JSON here, even plain text.
    val game = row("media")?.gameCard()
    return ChatMessage(
        id = id("id") ?: missing("id"),
        senderId = id("sender_id") ?: missing("sender_id"),
        // The order of a chat depends on it, so a message without a time is not a message.
        createdAt = date("created_at") ?: missing("created_at"),
        body = string("body"),
        recipientId = id("recipient_id"),
        game = game,
        hasOtherAttachment = game == null && !isStoryReply && (text("media_url") != null || "media" in this),
        isStoryReply = isStoryReply,
        storyLabel = text("story_label"),
        reply = row("reply")?.let { reply -> optional { reply.chatQuote() } },
        mentions =
            list("mentions") { ChatMention(it.id("id") ?: it.missing("id"), it.string("username") ?: it.missing("username")) }
                .toImmutableList(),
        reactions =
            list("reactions") {
                ChatReaction(it.string("emoji") ?: it.missing("emoji"), it.int("count") ?: 1, it.flag("mine", or = false))
            }.toImmutableList(),
        editedAt = date("edited_at"),
        removed = flag("removed", or = false),
        isSeen = flag("is_seen", or = false),
        readAt = date("read_at"),
        author = row("author")?.let { author -> optional { author.author() } },
    )
}

private fun JsonRow.chatQuote() = ChatQuote(
    id = id("id") ?: missing("id"),
    senderId = id("sender_id") ?: missing("sender_id"),
    author = text("author"),
    body = text("body"),
    title = text("title"),
)

/** A part that can not be read costs itself and not the message. */
private fun <T : Any> optional(read: () -> T): T? = try {
    read()
} catch (_: IllegalArgumentException) {
    null
}
