package me.onvo.domain.rooms

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** A room as strangers see it. It names no host and does not say if there is voice. */
data class Room(
    val id: String,
    val name: String,
    val capacity: Int,
    /** Every held seat: players, spectators, people reconnecting and tickets not used yet. */
    val occupied: Int,
    /** Connected players only. */
    val playing: Int,
    val listed: Boolean = true,
    val requiresApproval: Boolean = false,
    val requiresCode: Boolean = false,
    val locked: Boolean = false,
    /** Older room servers leave it out, and there it means true. */
    val allowGuests: Boolean = true,
    /** Null when the host is anonymous or the country is unknown. */
    val creatorCountry: String? = null,
    /** ISO 3166-1 alpha-2. Empty lets everyone in. */
    val allowedCountries: ImmutableList<String> = persistentListOf(),
) {
    val isFull: Boolean get() = occupied >= capacity
    val hasOpenSeat: Boolean get() = !locked && !isFull
}

/** One public room in the directory of many games. */
data class RoomEntry(
    val game: String,
    /** Drop the entry when the card of the game has another version. */
    val version: Int,
    val room: Room,
) {
    val id: String get() = room.id

    companion object {
        /**
         * Seats you can take now, then seats behind an approval or a code, then full, then
         * locked. Busier rooms first. Equal rooms keep the server's order.
         */
        fun arranged(entries: List<RoomEntry>): List<RoomEntry> = entries.sortedWith(compareBy(roomOrder) { it.room })
    }
}

/** See [RoomEntry.arranged]. */
val roomOrder: Comparator<Room> =
    compareBy<Room> { room ->
        when {
            room.locked -> 3
            room.isFull -> 2
            room.requiresApproval || room.requiresCode -> 1
            else -> 0
        }
    }.thenByDescending { it.playing }

/** The public room somebody is in, if their profile shows it. */
data class ProfileRoom(
    val game: String,
    val hosting: Boolean,
    val room: Room,
)

/** A new room. The host's seat is held for this login, and nobody can enter before the host. */
data class PreparedRoom(
    val roomId: String,
    val claimSeconds: Int,
)

/** What the main button of a room does for this viewer. */
sealed interface RoomGate {
    data object Gone : RoomGate

    data object Locked : RoomGate

    data object Full : RoomGate

    data object SignIn : RoomGate

    data class Join(
        val asGuest: Boolean,
        val approval: Boolean,
    ) : RoomGate

    companion object {
        /** @param room is null when it left the list or the room service said that it is gone. */
        fun resolve(
            room: Room?,
            gameAllowsGuests: Boolean,
            signedIn: Boolean,
        ): RoomGate = when {
            room == null -> Gone
            room.locked -> Locked
            room.isFull -> Full
            !signedIn && !(gameAllowsGuests && room.allowGuests) -> SignIn
            else -> Join(asGuest = !signedIn, approval = room.requiresApproval)
        }
    }
}

/** What the plan of a member allows in the rooms they open. */
data class RoomBenefits(
    /** "free" or "plus". */
    val tier: String,
    val voiceIncluded: Boolean,
    /** Rooms this member can keep open at the same time. */
    val hostedRooms: Int,
    /** Devices or tabs that can play at the same time. */
    val playSessions: Int,
    /** Null when a room lasts for as long as somebody plays. */
    val lifetimeSeconds: Int? = null,
    val prioritySeconds: Int = 0,
    val audioBitrate: Int = 0,
)
