package me.onvo.domain.chats

/**
 * Why nobody can write in a chat right now. Reading, copying and unsending stay possible.
 *
 * There is no case for a block by the other side: the server does not tell, and neither does
 * the app.
 */
sealed interface ChatLock {
    /** Everybody else left the group. */
    data class Alone(
        val canAdd: Boolean,
    ) : ChatLock

    /** The viewer blocked this person. */
    data object Blocked : ChatLock

    data object MustFollow : ChatLock

    data object MustBeFollowed : ChatLock

    /** The person takes no messages, or the account is gone. */
    data object Closed : ChatLock

    companion object {
        fun of(
            group: ChatGroup,
            viewer: String?,
        ): ChatLock? = if (group.members.size > 1) null else Alone(canAdd = group.ownerId == viewer)

        fun of(
            state: DirectChatState,
            isBlocked: Boolean,
            isGone: Boolean,
        ): ChatLock? = when {
            isBlocked || state.restriction == ChatRestriction.Blocking -> Blocked
            isGone || state.peerUnavailable -> Closed
            else ->
                when (state.restriction) {
                    null -> null
                    ChatRestriction.Followers -> MustFollow
                    ChatRestriction.Following -> MustBeFollowed
                    else -> Closed
                }
        }
    }
}
