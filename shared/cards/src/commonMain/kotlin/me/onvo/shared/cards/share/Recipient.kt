package me.onvo.shared.cards.share

import androidx.compose.runtime.Immutable
import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.DirectChat
import me.onvo.domain.chats.GroupChat
import me.onvo.domain.people.Author

/** Somebody, or a group, to send something to. */
@Immutable
data class Recipient(
    val id: ChatID,
    val kind: Kind,
) {
    sealed interface Kind {
        data class Person(
            val person: Author,
        ) : Kind

        data class Group(
            val name: String,
            val members: Int,
            val avatars: ImmutableList<String>,
        ) : Kind
    }

    constructor(person: Author) : this(ChatID.Direct(person.id), Kind.Person(person))

    constructor(group: GroupChat) : this(group.chat, Kind.Group(group.name, group.count, group.avatarUrls))

    val name: String
        get() =
            when (kind) {
                is Kind.Person -> kind.person.name
                is Kind.Group -> kind.name
            }

    /** A key for lists. */
    val key: String get() = (if (id.isGroup) "g" else "d") + id.value

    companion object {
        /** Chats by latest message, then people the person may know. Nobody appears twice. */
        fun suggested(
            groups: List<GroupChat>,
            chats: List<DirectChat>,
            people: List<Author>,
            me: String?,
        ): ImmutableList<Recipient> {
            val recent =
                groups.map { Recipient(it) to (it.updatedAt ?: it.lastMessage?.createdAt ?: Instant.DISTANT_PAST) } +
                    chats.map { Recipient(it.peer) to it.lastMessage.createdAt }
            // Stable, so equal dates keep the order of the server.
            return unique(recent.sortedByDescending { it.second }.map { it.first } + people.map { Recipient(it) }, me)
        }

        /** Groups with this name first, then people. */
        fun matches(
            query: String,
            groups: List<GroupChat>,
            people: List<Author>,
            me: String?,
        ): ImmutableList<Recipient> =
            unique(groups.filter { it.name.contains(query, ignoreCase = true) }.map { Recipient(it) } + people.map { Recipient(it) }, me)

        private fun unique(
            list: List<Recipient>,
            me: String?,
        ): ImmutableList<Recipient> = list
            .filter { recipient ->
                val person = (recipient.kind as? Kind.Person)?.person ?: return@filter true
                person.id != me && !person.isGuest && person.username.isNotEmpty()
            }.distinctBy { it.id }
            .toImmutableList()

        /** What to look for, or null when there is nothing to search with. */
        fun query(text: String): String? = text
            .trim()
            .removePrefix("@")
            .trim()
            .ifEmpty { null }
    }
}
