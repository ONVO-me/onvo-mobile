package me.onvo.feature.rooms.create

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import me.onvo.core.error.AppError
import me.onvo.core.paging.PagedState
import me.onvo.domain.games.Game
import me.onvo.domain.play.RoomEntryStatus
import me.onvo.domain.rooms.NewRoomForm
import me.onvo.domain.rooms.OpenedRoom
import me.onvo.domain.rooms.RoomBenefits
import me.onvo.feature.rooms.parts.LinkState

/** Opens a room. Without a game it starts with choosing one. */
object CreateContract {
    /** Which game the room is for. */
    sealed interface Phase {
        data object Choosing : Phase

        data object Loading : Phase

        data class Failed(
            val error: AppError,
        ) : Phase

        data class Ready(
            val game: Game,
        ) : Phase
    }

    /** What there is to choose from. */
    @Immutable
    data class Chooser(
        val text: String = "",
        val found: PagedState<Game> = PagedState(),
        /** Games this member played last. */
        val recent: ImmutableList<Game> = persistentListOf(),
        val saved: ImmutableList<Game> = persistentListOf(),
        val link: LinkState = LinkState(),
        /** Somebody wanted a room for a game for one. */
        val isSolo: Boolean = false,
    )

    /** After `room_limit`: the rooms that stand in the way. */
    @Immutable
    data class Hosted(
        val rooms: ImmutableList<OpenedRoom> = persistentListOf(),
        val isLoading: Boolean = true,
        val ending: ImmutableSet<String> = persistentSetOf(),
        val hasFailed: Boolean = false,
        /** Wants a yes before it ends for everybody. */
        val asksToEnd: OpenedRoom? = null,
    )

    @Immutable
    data class State(
        val phase: Phase = Phase.Choosing,
        val chooser: Chooser = Chooser(),
        val form: NewRoomForm? = null,
        /** The service refused the name of the hidden host, though it looked right here. */
        val hasBadNickname: Boolean = false,
        val showsMore: Boolean = false,
        /** Null until the service has answered. It decides about the voice by itself then. */
        val benefits: RoomBenefits? = null,
        /** The own country, for the note next to the allowed ones. */
        val country: String? = null,
        val isChoosingCountries: Boolean = false,
        /** The room goes onto an invitation, which only takes public rooms. */
        val needsPublicRoom: Boolean = false,
        /** An invitation or a chat waits for a room of exactly this game. */
        val hasErrand: Boolean = false,
        /** Whether public rooms show on the profile. Null when it is not offered here. */
        val showsOnProfile: Boolean? = null,
        /** How the way in goes. Null while nobody tries. */
        val entry: RoomEntryStatus? = null,
        /** Key of why the last try failed. */
        val refusal: String? = null,
        val hosted: Hosted? = null,
        /** The new room ends the one this device sits in. */
        val asksToLeave: Boolean = false,
        val isMember: Boolean = true,
        val isOnline: Boolean = true,
    ) {
        val game: Game? get() = (phase as? Phase.Ready)?.game

        val canCreate: Boolean
            get() = game != null && form?.isReady == true && entry == null && isOnline && hosted?.ending.isNullOrEmpty()
    }

    sealed interface Intent {
        // Game

        data object Retry : Intent

        data class Search(
            val text: String,
        ) : Intent

        data object RetrySearch : Intent

        data object MoreGames : Intent

        data class TypeLink(
            val text: String,
        ) : Intent

        data object RetryLink : Intent

        data class Choose(
            val game: Game,
        ) : Intent

        data object ChangeGame : Intent

        // Form

        data class Edit(
            val form: NewRoomForm,
        ) : Intent

        data class ShowMore(
            val isOpen: Boolean,
        ) : Intent

        data class ChooseCountries(
            val isOpen: Boolean,
        ) : Intent

        data class ToggleCountry(
            val code: String,
        ) : Intent

        data class ShowOnProfile(
            val isOn: Boolean,
        ) : Intent

        data object CopyCode : Intent

        /** The plan may have changed while its page was open. */
        data object RefreshPlan : Intent

        // Opening

        data object Create : Intent

        /** The answer to [State.asksToLeave]. */
        data class Leave(
            val isAgreed: Boolean,
        ) : Intent

        data object CancelEntry : Intent

        data class ReturnTo(
            val room: OpenedRoom,
        ) : Intent

        data class AskToEnd(
            val room: OpenedRoom?,
        ) : Intent

        data class End(
            val room: OpenedRoom,
        ) : Intent
    }

    sealed interface Effect {
        data object Close : Effect

        data class OpenRoom(
            val game: String,
            val room: String,
        ) : Effect

        data class CopyCode(
            val code: String,
        ) : Effect

        /** A change of the profile did not reach the server. */
        data class Failed(
            val error: AppError,
        ) : Effect
    }
}
