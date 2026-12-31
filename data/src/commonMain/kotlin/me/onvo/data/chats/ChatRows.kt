package me.onvo.data.chats

import kotlinx.collections.immutable.toImmutableList
import me.onvo.data.account.localizedWords
import me.onvo.data.api.JsonRow
import me.onvo.data.people.author
import me.onvo.data.posts.gameCard
import me.onvo.domain.chats.ChatBackground
import me.onvo.domain.chats.ChatDress
import me.onvo.domain.chats.ChatGroup
import me.onvo.domain.chats.ChatImage
import me.onvo.domain.chats.ChatMention
import me.onvo.domain.chats.ChatMessage
import me.onvo.domain.chats.ChatPage
import me.onvo.domain.chats.ChatQuote
import me.onvo.domain.chats.ChatReaction
import me.onvo.domain.chats.ChatRestriction
import me.onvo.domain.chats.ChatSkin
import me.onvo.domain.chats.ChatSkinList
import me.onvo.domain.chats.ChatStoryCard
import me.onvo.domain.chats.DirectChat
import me.onvo.domain.chats.DirectChatState
import me.onvo.domain.chats.GroupChat
import me.onvo.domain.chats.ImageAccess
import me.onvo.domain.chats.ImageQuota
import me.onvo.domain.chats.MessageTagCount
import me.onvo.domain.chats.RequestCount
import me.onvo.domain.people.LocalizedWords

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
                    theme = text("theme"),
                    background = row("background")?.let { bg -> optional { bg.chatBackground() } },
                    isRequest = flag("request", or = false),
                )
            },
        images = ImageAccess.of(text("images")),
        quota = row("image_quota")?.imageQuota(),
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
        images = ImageAccess.of(text("images")),
        quota = row("image_quota")?.imageQuota(),
    )
}

private fun JsonRow.chatGroup() = ChatGroup(
    id = id("id") ?: missing("id"),
    name = string("name").orEmpty(),
    muted = flag("muted", or = false),
    ownerId = id("owner_id") ?: missing("owner_id"),
    members = list("members") { it.author() }.toImmutableList(),
    theme = text("theme"),
    background = row("background")?.let { bg -> optional { bg.chatBackground() } },
)

internal fun JsonRow.requestCount() = RequestCount(
    count = int("count") ?: 0,
    unread = int("unread") ?: 0,
)

private fun JsonRow.imageQuota(): ImageQuota? {
    val limit = int("limit") ?: return null
    val left = int("left") ?: 0
    return ImageQuota(limit = limit, left = left.coerceAtLeast(0))
}

internal fun JsonRow.chatSkinList() = ChatSkinList(
    items = list("items") { it.chatSkin() }.toImmutableList(),
    photoNeedsPlus = row("photo")?.flag("plus", or = true) ?: true,
)

private fun JsonRow.chatSkin(): ChatSkin? {
    val id = text("id") ?: return null
    val light = row("light")?.chatThemeSide() ?: return null
    val dark = row("dark")?.chatThemeSide() ?: return null
    return ChatSkin(
        id = id,
        name = row("name")?.localizedWords() ?: LocalizedWords(),
        isPlus = flag("plus", or = false),
        light = light,
        dark = dark,
    )
}

private fun JsonRow.chatThemeSide(): ChatSkin.Side {
    val image =
        row("image")?.let { img ->
            img.text("url")?.let { url -> ChatSkin.Picture(url = url, smallUrl = img.text("small_url")) }
        }
    return ChatSkin.Side(
        ground = text("ground").orEmpty(),
        image = image,
        mine = texts("mine").toImmutableList(),
        onMine = text("on_mine").orEmpty(),
        theirs = text("theirs").orEmpty(),
        onTheirs = text("on_theirs").orEmpty(),
        accent = text("accent").orEmpty(),
        quiet = text("quiet").orEmpty(),
    )
}

internal fun JsonRow.chatBackground(): ChatBackground = ChatBackground(
    by = id("by"),
    light = row("light")?.chatThemeSide() ?: ChatSkin.Side(),
    dark = row("dark")?.chatThemeSide() ?: ChatSkin.Side(),
)

internal fun JsonRow.chatDress(): ChatDress = ChatDress(
    theme = text("theme"),
    background = row("background")?.let { bg -> optional { bg.chatBackground() } },
)

internal fun JsonRow.messageTagCount() = MessageTagCount(
    tag = text("tag") ?: text("game")?.let { "feedback:$it" } ?: missing("tag"),
    count = int("count") ?: 0,
    gameTitle = text("title") ?: text("game"),
)

internal fun JsonRow.chatMessage(): ChatMessage {
    val isStoryReply = string("media_type") == "story"
    // Old direct messages hold any JSON here, even plain text.
    val game = row("media")?.gameCard()
    val image = row("image")?.chatImage()
    val story = row("story")?.chatStoryCard()
    return ChatMessage(
        id = id("id") ?: missing("id"),
        senderId = id("sender_id") ?: missing("sender_id"),
        // The order of a chat depends on it, so a message without a time is not a message.
        createdAt = date("created_at") ?: missing("created_at"),
        body = string("body"),
        recipientId = id("recipient_id"),
        game = game,
        image = image,
        story = story,
        hasOtherAttachment = game == null && image == null && !isStoryReply && (text("media_url") != null || "media" in this),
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

private fun JsonRow.chatImage(): ChatImage? {
    val url = text("url") ?: return null
    return ChatImage(
        url = url,
        largeUrl = text("large_url") ?: url,
        width = int("width") ?: 0,
        height = int("height") ?: 0,
    )
}

private fun JsonRow.chatStoryCard(): ChatStoryCard? {
    val id = id("id") ?: return null
    val expiresAt = date("expires_at") ?: return null
    return ChatStoryCard(
        id = id,
        imageUrl = text("image_url"),
        title = text("title"),
        expiresAt = expiresAt,
    )
}

private fun JsonRow.chatQuote() = ChatQuote(
    id = id("id") ?: missing("id"),
    senderId = id("sender_id") ?: missing("sender_id"),
    author = text("author"),
    body = text("body"),
    title = text("title"),
    image = text("image"),
)

/** A part that can not be read costs itself and not the message. */
private fun <T : Any> optional(read: () -> T): T? = try {
    read()
} catch (_: IllegalArgumentException) {
    null
}
