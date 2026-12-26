package me.onvo.feature.player.room

import me.onvo.play.contract.RoomListing

/** A reason why a room is harder to enter than a tap. */
sealed interface RoomLimit {
    data class Countries(
        val codes: List<String>,
    ) : RoomLimit

    data object Locked : RoomLimit

    data object Full : RoomLimit

    data object Code : RoomLimit

    data object Approval : RoomLimit

    companion object {
        fun all(room: RoomListing): List<RoomLimit> = buildList {
            if (room.allowedCountries.isNotEmpty()) add(Countries(room.allowedCountries))
            if (room.locked) add(Locked)
            // The seat of the owner is held, so a full room is not full for them.
            if (room.isFull && room.claimOwner != true) add(Full)
            if (room.requiresCode) add(Code)
            if (room.requiresApproval) add(Approval)
        }
    }
}

val RoomListing.isFull: Boolean get() = occupied >= capacity

/** Whether the row in the list leads anywhere. */
val RoomListing.hasOpenSeat: Boolean get() = !locked && !isFull

/** How many people play in public rooms right now. */
data class RoomActivity(
    val playing: Int,
    val rooms: Int,
) {
    companion object {
        /** The service lists no more rooms than this, so a full list is not everything. */
        private const val LONGEST_LIST = 100

        /**
         * @param list the public rooms, once they are loaded. Newer than the numbers of the card.
         * @param playing from the card of the game, like [rooms]. Null when nobody knows.
         */
        fun of(
            list: List<RoomListing>?,
            playing: Int?,
            rooms: Int?,
        ): RoomActivity? = when {
            list != null && list.size < LONGEST_LIST -> RoomActivity(list.sumOf { it.playing }, list.size)
            playing != null && rooms != null -> RoomActivity(playing, rooms)
            else -> null
        }
    }
}

/** What the main button of an invitation does. */
sealed interface InviteGate {
    data object Checking : InviteGate

    data object ReturnToRoom : InviteGate

    data object StartHosting : InviteGate

    data object SignIn : InviteGate

    data class HostAway(
        val untilMillis: Long,
    ) : InviteGate

    data object Locked : InviteGate

    data object Full : InviteGate

    data object Request : InviteGate

    data object Join : InviteGate

    val isEnabled: Boolean get() = isOwner || this == SignIn || this == Request || this == Join

    /** The owner takes the seat back without a code or a choice of identity. */
    val isOwner: Boolean get() = this == ReturnToRoom || this == StartHosting

    companion object {
        /** @param room null until the room has answered. */
        fun of(
            room: RoomListing?,
            hasAccount: Boolean,
            nowMillis: Long,
        ): InviteGate {
            if (room == null) return Checking
            val hostReturn = room.hostReturnAt?.toLong()
            return when {
                room.claimOwner == true -> if (hostReturn == null) StartHosting else ReturnToRoom
                room.allowGuests == false && !hasAccount -> SignIn
                hostReturn != null && hostReturn > nowMillis -> HostAway(hostReturn)
                room.locked -> Locked
                room.isFull -> Full
                room.requiresApproval -> Request
                else -> Join
            }
        }
    }
}

/** Room codes: 4 to 32 plain letters, digits, underscores and dashes. Case matters. */
object RoomCode {
    const val MAX_LENGTH = 32

    fun isValid(code: String): Boolean =
        code.length in 4..MAX_LENGTH && code.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' || it == '-' }
}

/** Which servers may be asked for the pictures of people in a room. Another one would learn who is where. */
object RoomPhoto {
    private val hosts = listOf("cdn.oblien.com", "cdn.onvo.me")

    fun isTrusted(address: String): Boolean {
        val scheme = address.substringBefore("://", "")
        if (!scheme.equals("https", ignoreCase = true)) return false
        val authority = address.substringAfter("://").takeWhile { it != '/' && it != '?' && it != '#' && it != '\\' }
        if ('@' in authority) return false
        val host = authority.substringBefore(':').lowercase()
        return hosts.any { host == it || host.endsWith(".$it") }
    }
}
