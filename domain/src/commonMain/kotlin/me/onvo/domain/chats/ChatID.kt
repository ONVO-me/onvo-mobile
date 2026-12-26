package me.onvo.domain.chats

/**
 * Names a chat everywhere: repositories, saved copies and the outbox. Direct chats use the
 * account ID of the other person, groups their own ID.
 */
sealed interface ChatID {
    val value: String

    data class Direct(
        val userId: String,
    ) : ChatID {
        override val value get() = userId
    }

    data class Group(
        val groupId: String,
    ) : ChatID {
        override val value get() = groupId
    }

    val isGroup: Boolean get() = this is Group
}
