package me.onvo.domain.rooms

import kotlin.time.Instant
import me.onvo.core.error.AppError
import me.onvo.domain.games.Game

/** What the main button of a room does for this person. */
sealed interface RoomAction {
    /** This device already sits in the room. */
    data object Back : RoomAction

    /** The own seat waits for its host for a moment. */
    data object ReturnToSeat : RoomAction

    data object StartHosting : RoomAction

    data object Gone : RoomAction

    data class HostAway(
        val until: Instant,
    ) : RoomAction

    data object Locked : RoomAction

    data object Full : RoomAction

    data object SignIn : RoomAction

    /** The host has to let this person in. */
    data object Request : RoomAction

    data class Join(
        val asGuest: Boolean,
    ) : RoomAction

    val isEnabled: Boolean
        get() =
            when (this) {
                Gone, is HostAway, Locked, Full -> false
                Back, ReturnToSeat, StartHosting, SignIn, Request, is Join -> true
            }

    /** Leads into the room, so it needs a connection. */
    val enters: Boolean get() = this == ReturnToSeat || this == StartHosting || this == Request || this is Join

    /** The host takes the seat back without a code or a choice of identity. */
    val isOwnSeat: Boolean get() = this == ReturnToSeat || this == StartHosting

    /**
     * Whether a name can be typed. The seat of a host who was already there keeps its own.
     *
     * @param isHidden a guest, or a member who enters without the profile.
     * @param reservesHiddenSeat the room holds the seat of its host without a profile.
     */
    fun asksForNickname(
        isHidden: Boolean,
        reservesHiddenSeat: Boolean,
    ): Boolean = when (this) {
        Request, is Join, Locked, Full, is HostAway -> isHidden
        StartHosting -> reservesHiddenSeat
        Back, ReturnToSeat, SignIn, Gone -> false
    }

    fun titleKey(isShort: Boolean = false): String = when (this) {
        Back, ReturnToSeat -> "rooms.back"
        StartHosting -> "rooms.startHosting"
        Gone -> "rooms.state.gone"
        is HostAway -> "player.host.away"
        Locked -> "rooms.state.locked"
        Full -> "rooms.state.full"
        SignIn -> if (isShort) "rooms.signIn" else "rooms.joinSignIn"
        Request -> if (isShort) "rooms.request.short" else "rooms.request"
        is Join -> if (asGuest && !isShort) "rooms.joinGuest" else "rooms.join"
    }

    companion object {
        /** For lists, cards and profiles, which only know the public side of a room. */
        fun of(
            room: Room,
            game: Game,
            isMember: Boolean,
            isInside: Boolean,
        ): RoomAction = if (isInside) Back else gate(room, game.allowsGuests, isMember)

        /**
         * With everything the room service tells this login. The first match wins.
         *
         * @param details null once the room service said that the room is not available.
         */
        fun of(
            details: RoomDetails?,
            gameAllowsGuests: Boolean,
            isMember: Boolean,
            isInside: Boolean,
            now: Instant,
        ): RoomAction = when {
            isInside -> Back
            details == null -> Gone
            details.claimsSeat -> if (details.hostReturnAt == null) StartHosting else ReturnToSeat
            details.hostReturnAt != null && details.hostReturnAt > now -> HostAway(details.hostReturnAt)
            else -> gate(details.room, gameAllowsGuests, isMember)
        }

        private fun gate(
            room: Room,
            gameAllowsGuests: Boolean,
            isMember: Boolean,
        ): RoomAction = when (val gate = RoomGate.resolve(room, gameAllowsGuests, isMember)) {
            RoomGate.Gone -> Gone
            RoomGate.Locked -> Locked
            RoomGate.Full -> Full
            RoomGate.SignIn -> SignIn
            is RoomGate.Join -> if (gate.approval) Request else Join(gate.asGuest)
        }
    }
}

/** The one mark on a cover that says why a room is harder to enter. */
enum class RoomMark(
    val titleKey: String,
) {
    Locked("rooms.state.locked"),
    Full("rooms.state.full"),
    Approval("rooms.state.approval"),
    Code("rooms.state.code"),
    ;

    companion object {
        fun of(room: Room): RoomMark? = when {
            room.locked -> Locked
            room.isFull -> Full
            room.requiresApproval -> Approval
            room.requiresCode -> Code
            else -> null
        }
    }
}

/** One room with everything the room service tells this login, private rooms too. */
data class RoomDetails(
    val room: Room,
    /** This login opened the room, and its seat is free for it. */
    val claimsSeat: Boolean = false,
    /** Until when the room waits for a host who dropped out. */
    val hostReturnAt: Instant? = null,
    /** The seat that waits for this login hides the profile. */
    val claimsAnonymously: Boolean = false,
    /** The name that seat was opened with. */
    val guestName: String? = null,
)

/** What asking for one room gave. Only the room service itself can say that a room is gone. */
sealed interface RoomCheck {
    data class Found(
        val details: RoomDetails,
    ) : RoomCheck

    data class Failed(
        val problem: RoomProblem,
        val error: AppError? = null,
    ) : RoomCheck
}

/** Why the facts of a room could not be read. A lost connection is not a closed room. */
enum class RoomProblem {
    Gone,
    Offline,
    Unreachable,

    /** A private room of a game for members. Guests learn nothing about it. */
    NeedsAccount,
    TooOften,
}
