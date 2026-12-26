package me.onvo.domain.chats

import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.domain.games.GameRef
import me.onvo.domain.people.Author

internal val noon = Instant.parse("2026-12-24T12:00:00Z")

internal fun at(seconds: Int): Instant = Instant.fromEpochSeconds(seconds.toLong())

internal fun message(
    id: String,
    from: String = "2",
    body: String? = "Hi",
    at: Instant = noon,
    reply: ChatQuote? = null,
    story: Boolean = false,
    removed: Boolean = false,
    seen: Boolean = false,
    mentions: List<ChatMention> = emptyList(),
    game: GameRef? = null,
) = ChatMessage(
    id = id,
    senderId = from,
    createdAt = at,
    body = body,
    game = game,
    isStoryReply = story,
    reply = reply,
    mentions = mentions.toImmutableList(),
    removed = removed,
    isSeen = seen,
)

internal fun person(id: String) = Author(id = id, username = "user$id")

internal fun directRow(
    peer: String,
    at: Int,
    message: String = "m",
    last: ChatMessage? = null,
) = DirectChat(peer = person(peer), lastMessage = last ?: message(message, peer, at = at(at)))

internal fun groupRow(
    id: String,
    at: Int? = null,
    last: ChatMessage? = null,
    count: Int = 3,
    sender: String? = null,
) = GroupChat(
    groupId = id,
    name = "G",
    muted = false,
    unread = 0,
    count = count,
    avatarUrls = persistentListOf(),
    mentionId = null,
    sender = sender,
    updatedAt = at?.let(::at),
    lastMessage = last,
)
