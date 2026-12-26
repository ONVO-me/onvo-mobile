package me.onvo.domain.games

import me.onvo.core.text.trimmedTo

/**
 * How a game or a room can be shared: as a card, or only as an address in a text.
 *
 * The server takes cards of Store games and of public rooms with a free seat. Everything else
 * still reaches people, because its address always works for whoever has it.
 */
data class SharePlan(
    val game: String,
    val isMultiplayer: Boolean,
    val room: RoomFacts? = null,
    /** What the person chose under "Share as". Only counts when there is a choice. */
    val wantsInvite: Boolean = true,
) {
    /** What is known about the room. All false until its first answer is there. */
    data class RoomFacts(
        val id: String,
        /** Null while nobody knows if the room is public. */
        val isListed: Boolean? = null,
        val isLocked: Boolean = false,
        val isFull: Boolean = false,
        val requiresCode: Boolean = false,
        val allowsGuests: Boolean = true,
        /** This person can change the room from here. */
        val isMine: Boolean = false,
    )

    enum class Note { Locked, Full, Unlisted, LinkOnly, Code, AccountOnly }

    val isLinkGame: Boolean get() = GameID.isLink(game)

    /** Has rooms and is in the Store, so people can answer an invitation to it. */
    val offersInvite: Boolean get() = isMultiplayer && room == null && !isLinkGame

    val kind: GameShareKind
        get() =
            when {
                room != null -> GameShareKind.Room
                offersInvite && wantsInvite -> GameShareKind.Invite
                else -> GameShareKind.Game
            }

    /** The server takes a card of it. If not, people get the address as text. */
    val takesCard: Boolean
        get() =
            when {
                isLinkGame -> false
                room == null -> true
                else -> room.isListed == true && !room.isLocked && !room.isFull
            }

    /** The card to send. Null when only the address can be sent. */
    val share: GameShare? get() = if (takesCard) GameShare(game, kind, room?.id) else null

    /** The most important thing to know before sharing. */
    val note: Note?
        get() =
            when {
                room != null && room.isLocked && room.isMine -> Note.Locked
                room != null && room.isFull -> Note.Full
                room != null && room.isListed == false && !isLinkGame -> Note.Unlisted
                isLinkGame -> Note.LinkOnly
                room != null && room.requiresCode -> Note.Code
                room != null && !room.allowsGuests -> Note.AccountOnly
                else -> null
            }

    /** The address people get. It never carries the code of a room. */
    fun address(site: String = GameAddress.SITE): String = when {
        room != null -> GameAddress.Room(game, room.id)
        else -> GameAddress.Page(game, isInvite = kind == GameShareKind.Invite)
    }.url(site)

    /**
     * The text of the message. An address stays its last word, because that is where every
     * client looks for one to turn into a card.
     */
    fun text(
        message: String,
        limit: Int,
        site: String = GameAddress.SITE,
    ): String {
        if (takesCard) return message.trimmedTo(limit)
        val address = address(site)
        val words = message.trimmedTo(limit - address.length - 1)
        return if (words.isEmpty()) address else words + "\n" + address
    }

    /** What the message field starts with. A private game is sent as its address alone. */
    val messageKey: String?
        get() =
            when (kind) {
                GameShareKind.Room -> "invite.message.room"
                GameShareKind.Invite -> "invite.message.play"
                GameShareKind.Game -> if (isLinkGame) null else "invite.message.game"
            }
}
