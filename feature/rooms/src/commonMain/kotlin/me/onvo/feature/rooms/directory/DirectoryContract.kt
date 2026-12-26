package me.onvo.feature.rooms.directory

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.core.error.AppError
import me.onvo.domain.games.Game
import me.onvo.domain.rooms.RoomFilter
import me.onvo.domain.rooms.RoomItem
import me.onvo.feature.rooms.parts.LinkState

/** The room directory: which games were asked, what is open there and what the filters leave. */
object DirectoryContract {
    sealed interface Phase {
        data object Loading : Phase

        data object Loaded : Phase

        /** Nothing to show. A failed refresh shows as [State.isStale] instead. */
        data class Failed(
            val error: AppError,
        ) : Phase
    }

    @Immutable
    data class State(
        val phase: Phase = Phase.Loading,
        /** What the filters leave of [found]. */
        val rooms: ImmutableList<RoomItem> = persistentListOf(),
        /** How many rooms are known without the filters. */
        val found: Int = 0,
        /** Rooms that opened since the list was put in order. They wait for a tap. */
        val arrivals: Int = 0,
        /** Only rooms of these games. Empty means all of them. */
        val games: ImmutableList<Game> = persistentListOf(),
        /** The page of one game cannot let go of it. */
        val isOneGame: Boolean = false,
        /** Games to open a room for while nobody plays. */
        val hosts: ImmutableList<Game> = persistentListOf(),
        val filter: RoomFilter = RoomFilter(),
        val offersGuestFilter: Boolean = false,
        val showsRows: Boolean = false,
        val isRefreshing: Boolean = false,
        val isLoadingMore: Boolean = false,
        val hasMore: Boolean = true,
        /** Two refreshes in a row failed. One lost answer is nobody's business. */
        val isStale: Boolean = false,
        val isOnline: Boolean = true,
        val isMember: Boolean = true,
        /** The room this device sits in. */
        val ownRoom: String? = null,
        val isChoosingGames: Boolean = false,
        val isJoiningByLink: Boolean = false,
        val link: LinkState = LinkState(),
    ) {
        /** "Nothing found" has to wait until there is nowhere left to look. */
        val looksFurther: Boolean get() = filter.isActive && rooms.size < FEW && hasMore && !isStale

        /** For the bar of a page. The empty page has its own way to host. */
        val showsHostButton: Boolean get() = phase == Phase.Loaded && found > 0

        /** The game that a new room would be for, when there is no choice. */
        val onlyGame: Game? get() = games.singleOrNull()
    }

    sealed interface Intent {
        /** Somebody looks at the rooms right now. Comes every few seconds. */
        data object Poll : Intent

        data object Refresh : Intent

        data object LoadMore : Intent

        /** The games with a card on screen, and whether the first room is among them. */
        data class Visible(
            val games: Set<String>,
            val isAtTop: Boolean,
        ) : Intent

        data class Search(
            val text: String,
        ) : Intent

        data object ToggleOpenSeats : Intent

        data object ToggleGuests : Intent

        data object ClearFilter : Intent

        data object ToggleLayout : Intent

        data object ShowArrivals : Intent

        data class ChooseGames(
            val isOpen: Boolean,
        ) : Intent

        data class JoinByLink(
            val isOpen: Boolean,
        ) : Intent

        data class TypeLink(
            val text: String,
        ) : Intent

        data object RetryLink : Intent

        data class SetGames(
            val games: List<Game>,
        ) : Intent

        /** The games of a link, which only names them. */
        data class SetGameIds(
            val ids: List<String>,
        ) : Intent
    }

    sealed interface Effect {
        data object ScrollToTop : Effect

        /** Somebody pasted an invitation. */
        data class OpenRoom(
            val game: String,
            val room: String,
        ) : Effect

        data class Failed(
            val error: AppError,
        ) : Effect
    }

    /** With fewer rooms than this a filter looks through more games. */
    const val FEW = 4
}
