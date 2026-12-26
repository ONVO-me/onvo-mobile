package me.onvo.feature.rooms.preview

import androidx.compose.runtime.Immutable
import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameLimits
import me.onvo.domain.play.RoomEntryStatus
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomAction
import me.onvo.domain.rooms.RoomItem
import me.onvo.domain.rooms.RoomProblem

/** One room before entering it, from every place that leads into one. It never joins by itself. */
object PreviewContract {
    @Immutable
    data class State(
        val roomId: String,
        val game: Game? = null,
        /** The newest facts. The first ones come from the list that was tapped. */
        val room: Room? = null,
        /** What the main button does. Null until enough is known. */
        val action: RoomAction? = null,
        val isGone: Boolean = false,
        /** Why the facts on screen may be old. */
        val problem: RoomProblem? = null,
        /** A private room of a game for members. Guests learn nothing about it. */
        val needsAccount: Boolean = false,
        /** Open rooms of the same game, after this one ended. */
        val others: ImmutableList<RoomItem> = persistentListOf(),
        val code: String = "",
        val hasWrongCode: Boolean = false,
        val isAnonymous: Boolean = false,
        /** How somebody without a profile wants to be called. Without one the seat gets a number. */
        val nickname: String = "",
        val hasBadNickname: Boolean = false,
        /** The seat that waits for this host was opened without the profile. */
        val reservesHiddenSeat: Boolean = false,
        val watchesOnly: Boolean = false,
        /** Too many tries. The service listens again at this time. */
        val blockedUntil: Instant? = null,
        /** Key of why the last try failed. */
        val refusal: String? = null,
        /** The room asks for a country, and the profile of this member names none. */
        val missesCountry: Boolean = false,
        /** How the way in goes. Null while nobody tries. */
        val entry: RoomEntryStatus? = null,
        /** Entering ends the room this device sits in. */
        val asksToLeave: Boolean = false,
        val isMember: Boolean = false,
        val isOnline: Boolean = true,
    ) {
        /** Nothing is known yet besides two addresses. */
        val isChecking: Boolean get() = room == null && !isGone && !needsAccount && problem == null

        /** The host does not need the code of the own room. */
        val needsCode: Boolean
            get() = room?.requiresCode == true && action?.let { !it.isOwnSeat && it != RoomAction.Back && it != RoomAction.SignIn } == true

        /** Somebody who enters can choose how the others see them. */
        val choosesIdentity: Boolean
            get() =
                when (action) {
                    RoomAction.Request, is RoomAction.Join, RoomAction.Locked, RoomAction.Full, is RoomAction.HostAway -> true
                    else -> false
                }

        val asksForNickname: Boolean get() = action?.asksForNickname(!isMember || isAnonymous, reservesHiddenSeat) == true

        val canPress: Boolean
            get() {
                val action = action ?: return false
                if (!action.isEnabled || entry != null || blockedUntil != null) return false
                if (action.enters && !isOnline) return false
                return !needsCode || GameLimits.isRoomCode(code.trim())
            }
    }

    sealed interface Intent {
        /** The sheet is on screen. Comes every few seconds. */
        data object Poll : Intent

        data object Refresh : Intent

        data class Code(
            val text: String,
        ) : Intent

        data class Anonymous(
            val isOn: Boolean,
        ) : Intent

        data class Nickname(
            val text: String,
        ) : Intent

        data class WatchOnly(
            val isOn: Boolean,
        ) : Intent

        /** The main button. */
        data object Press : Intent

        /** The answer to [State.asksToLeave]. */
        data class Leave(
            val isAgreed: Boolean,
        ) : Intent

        data object CancelEntry : Intent
    }

    sealed interface Effect {
        data object Close : Effect

        data object SignIn : Effect

        /** Nothing was sent, because something has to be changed first. */
        data object Refused : Effect

        /** The code has to be typed again. */
        data object FocusCode : Effect
    }
}
