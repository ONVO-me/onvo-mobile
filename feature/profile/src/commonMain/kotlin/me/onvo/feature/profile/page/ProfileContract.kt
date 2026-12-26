package me.onvo.feature.profile.page

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.core.error.AppError
import me.onvo.domain.games.Game
import me.onvo.domain.people.Author
import me.onvo.domain.people.Profile
import me.onvo.domain.rooms.ProfileRoom
import me.onvo.domain.rooms.RoomAction
import me.onvo.shared.people.list.SuggestedPeople

/** What the page starts with. */
data class ProfileTarget(
    /** A username, or an account ID from a push and for the own tab. */
    val handle: String,
    val tab: ProfileTab = ProfileTab.Posts,
    /** Opens with the question box ready to type. */
    val asks: Boolean = false,
    /** Starts this story once the profile is there. */
    val story: String? = null,
    /** The You tab, which has no way back and shows the ways to everything else. */
    val isRoot: Boolean = false,
)

object ProfileContract {
    @Immutable
    data class State(
        val target: ProfileTarget,
        /** Known from the card that led here, before the profile is loaded. */
        val person: Author? = null,
        val profile: Profile? = null,
        /** Nothing can be shown, and why. */
        val problem: Problem? = null,
        /** What is on screen is from an earlier visit. */
        val isStale: Boolean = false,
        val isRefreshing: Boolean = false,
        val me: String? = null,
        val isMember: Boolean = false,
        val games: ProfileGames = ProfileGames(),
        val gamesList: GamesList = GamesList(),
        val stories: ProfileStories? = null,
        val suggested: SuggestedPeople? = null,
        /** The people below the buttons, after a new follow. */
        val showsSuggested: Boolean = false,
        /** Who asks to follow the own private account. */
        val requests: ImmutableList<Author> = persistentListOf(),
        val hasMoreRequests: Boolean = false,
        val chosenTab: ProfileTab = target.tab,
    ) {
        val isSelf: Boolean get() = profile?.let { it.id == me } ?: target.isRoot
        val access: Profile.Access get() = profile?.access(isSelf) ?: Profile.Access.Open
        val isOpen: Boolean get() = profile != null && access == Profile.Access.Open
        val shownPerson: Author? get() = profile?.author ?: person
        val band: ProfileBand
            get() =
                when {
                    profile != null -> ProfileBand.of(profile, access, games.shown)
                    person?.isPrivate == true -> ProfileBand.None
                    else -> ProfileBand.Face
                }
        val tabs: ImmutableList<ProfileTab> get() = ProfileTab.shown(isSelf, games.shown.size)

        /** A link can ask for a tab that this profile does not have. */
        val tab: ProfileTab get() = chosenTab.takeIf { it in tabs } ?: ProfileTab.Posts
    }

    @Immutable
    data class GamesList(
        val hasMore: Boolean = false,
        val isLoadingMore: Boolean = false,
        val moreError: AppError? = null,
    )

    @Immutable
    sealed interface Problem {
        data object NotFound : Problem

        /** Suspended, deactivated or deleted. */
        data class Closed(
            val username: String,
            val status: Profile.Status,
        ) : Problem

        data class Failed(
            val error: AppError,
        ) : Problem
    }

    /** The public room this person plays in now. */
    @Immutable
    data class Presence(
        val room: ProfileRoom,
        val game: Game,
        val isInside: Boolean,
        val isMember: Boolean,
    ) {
        val action: RoomAction get() = RoomAction.of(room.room, game, isMember, isInside)
    }

    sealed interface Intent {
        /** The page came on screen. Followers change without any event, so it asks again. */
        data object Appeared : Intent

        data object Refresh : Intent

        data class Choose(
            val tab: ProfileTab,
        ) : Intent

        data class GameAppeared(
            val id: String,
        ) : Intent

        data object MoreGames : Intent

        data class Pin(
            val gameId: String,
            val pinned: Boolean,
        ) : Intent

        /** A new follow or request, made with the button of the page. */
        data object Followed : Intent
    }

    sealed interface Effect {
        data class ShowStory(
            val story: String,
            val order: List<String>?,
            val owner: String?,
        ) : Effect

        data class Say(
            val key: String,
            val isError: Boolean = false,
            val values: Map<String, String> = emptyMap(),
        ) : Effect
    }
}
