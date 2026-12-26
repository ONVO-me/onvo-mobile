package me.onvo.feature.inbox

import kotlin.time.Instant
import kotlinx.collections.immutable.toImmutableList
import me.onvo.domain.chats.ChatGroup
import me.onvo.domain.chats.ChatMessage
import me.onvo.domain.chats.DirectChat
import me.onvo.domain.chats.GroupChat
import me.onvo.domain.chats.InboxEntry
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.people.Author
import me.onvo.domain.questions.Question

const val ME = "1"

val room = GameRef(id = "slipstream", kind = GameShareKind.Room, room = "r", title = "Slipstream")

fun at(seconds: Int): Instant = Instant.fromEpochSeconds(seconds.toLong())

fun message(
    from: String,
    body: String?,
    at: Int = 1,
    id: String = "m",
    game: GameRef? = null,
) = ChatMessage(id = id, senderId = from, createdAt = at(at), body = body, game = game)

fun person(id: String) = Author(id = id, username = "user$id")

fun direct(
    peer: String,
    at: Int = 1,
    message: String = "m",
    unread: Int = 0,
    last: ChatMessage? = null,
) = DirectChat(person(peer), last ?: message(from = peer, body = "Hi", at = at, id = message), unread)

fun group(
    id: String,
    at: Int = 1,
    unread: Int = 0,
    count: Int = 3,
    last: ChatMessage? = null,
    sender: String? = null,
) = GroupChat(
    groupId = id,
    name = "Group $id",
    muted = false,
    unread = unread,
    count = count,
    avatarUrls = emptyList<String>().toImmutableList(),
    mentionId = null,
    sender = sender,
    updatedAt = at(at),
    lastMessage = last,
)

fun question(
    id: String,
    at: Int = 1,
    body: String = "?",
    isFlagged: Boolean = false,
) = Question(id = id, createdAt = at(at), body = body, isFlagged = isFlagged, senderKey = "key$id")

fun members(
    vararg ids: String,
    owner: String = ids.first(),
    id: String = "7",
) = ChatGroup(id = id, name = "Group $id", muted = false, ownerId = owner, members = ids.map(::person).toImmutableList())

fun entry(chat: DirectChat) = InboxEntry.Direct(chat)

fun entry(chat: GroupChat) = InboxEntry.Group(chat)
