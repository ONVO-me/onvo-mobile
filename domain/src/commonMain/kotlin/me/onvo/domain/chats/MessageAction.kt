package me.onvo.domain.chats

/** What can be done with a message, in the order of its menu. Reactions are a row of their own. */
enum class MessageAction {
    View,
    Reply,

    /** Opens a room of the game this message shares. */
    CreateRoom,
    Copy,
    Edit,
    Report,
    Unsend,

    // For a message that did not go out.
    Retry,
    Discard,
    ;

    companion object {
        /**
         * @param isOpen the viewer may write in this chat.
         * @param canPlay the message invites to a game in its current release.
         */
        fun menu(
            line: ChatLine,
            isOpen: Boolean,
            isGroup: Boolean,
            canPlay: Boolean,
        ): List<MessageAction> {
            if (line.message.removed) return emptyList()
            val hasText = !line.message.body.isNullOrBlank()
            return when (line.delivery) {
                ChatLine.Delivery.Sending -> if (hasText) listOf(Copy) else emptyList()
                ChatLine.Delivery.Waiting, is ChatLine.Delivery.Failed -> listOfNotNull(Retry, Copy.takeIf { hasText }, Edit, Discard)
                ChatLine.Delivery.Sent, ChatLine.Delivery.Read, null ->
                    buildList {
                        if (isOpen) add(Reply)
                        if (isOpen && canPlay) add(CreateRoom)
                        if (hasText) add(Copy)
                        if (line.isMine) {
                            if (isOpen && hasText) add(Edit)
                            add(Unsend)
                        } else if (isGroup) {
                            add(Report)
                        }
                    }
            }
        }

        fun canReact(
            line: ChatLine,
            isOpen: Boolean,
        ): Boolean = isOpen && line.isSettled && !line.message.removed
    }
}
