package me.onvo.domain.chats

import kotlinx.collections.immutable.ImmutableList
import me.onvo.domain.people.Author

/** A private group with the people in it. */
data class ChatGroup(
    val id: String,
    val name: String,
    val muted: Boolean,
    /** The only person who may add and remove others. */
    val ownerId: String,
    val members: ImmutableList<Author>,
    val theme: String? = null,
    val background: ChatBackground? = null,
) {
    fun role(userId: String?): GroupRole? = when {
        members.none { it.id == userId } -> null
        userId == ownerId -> GroupRole.Owner
        else -> GroupRole.Member
    }

    companion object {
        /** The owner included. */
        const val MAX_MEMBERS = 32
        const val MAX_NAME_LENGTH = 64
    }
}

/** The server knows these two. When the owner leaves, somebody else becomes it. */
enum class GroupRole {
    Owner,
    Member,
    ;

    val canManagePeople: Boolean get() = this == Owner
}

/** What leaving a group means. */
enum class GroupLeaving {
    Member,

    /** Somebody else becomes the owner. */
    Owner,

    /** Nobody is left, so the group and its messages are deleted. */
    Last,
}

/** How many people can still be chosen for a group. */
data class GroupRoom(
    val fewest: Int,
    val most: Int,
) {
    fun fits(count: Int): Boolean = count in fewest..most

    companion object {
        /** A new group. Whoever makes it counts as well. */
        val New = GroupRoom(fewest = 2, most = ChatGroup.MAX_MEMBERS - 1)

        /** [members] is how many are in the group already. */
        fun adding(members: Int) = GroupRoom(fewest = 1, most = maxOf(0, ChatGroup.MAX_MEMBERS - members))
    }
}
