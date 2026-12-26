package me.onvo.domain.chats

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import me.onvo.domain.people.Author

/** A row of the direct chats. The list of shared games has a row per message, not per person. */
data class DirectChat(
    val peer: Author,
    val lastMessage: ChatMessage,
    val unread: Int = 0,
    val muted: Boolean = false,
) {
    val id: String get() = "${peer.id}:${lastMessage.id}"
    val chat: ChatID get() = ChatID.Direct(peer.id)
}

/** A row of the groups. */
data class GroupChat(
    val groupId: String,
    val name: String,
    val muted: Boolean,
    val unread: Int,
    /** Members, the viewer included. */
    val count: Int,
    val avatarUrls: ImmutableList<String>,
    /** An unread message that names the viewer. */
    val mentionId: String?,
    /** The name of the person who wrote last. */
    val sender: String?,
    val updatedAt: Instant?,
    val lastMessage: ChatMessage?,
) {
    val id: String get() = "$groupId:${lastMessage?.id.orEmpty()}"
    val chat: ChatID get() = ChatID.Group(groupId)
}
