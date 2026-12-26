package me.onvo.feature.games.page

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import me.onvo.core.error.AppError
import me.onvo.core.state.LoadState
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameDiscussion
import me.onvo.domain.games.GameID
import me.onvo.domain.games.GameViewer
import me.onvo.domain.games.MoreGames
import me.onvo.domain.people.Author
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomAction
import me.onvo.feature.games.replies.RepliesIntent
import me.onvo.feature.games.replies.RepliesNotice
import me.onvo.feature.games.replies.RepliesState
import me.onvo.navigation.GameFocus
import me.onvo.navigation.SignInReason

@Immutable
sealed interface GamePagePhase {
    data object Loading : GamePagePhase

    data object Ready : GamePagePhase

    /** Unpublished, a link that was turned off, or a wrong address. The art stays when it is known. */
    data object Gone : GamePagePhase

    data class Failed(
        val error: AppError,
    ) : GamePagePhase
}

/** What the main button does. */
enum class PlayAction {
    Play,

    /** A Store game lets a guest in only through a room. */
    SignIn,

    /** The game runs behind this page. */
    Back,
}

@Immutable
data class GamePageState(
    val id: String,
    val phase: GamePagePhase = GamePagePhase.Loading,
    val game: Game? = null,
    /** Null for a guest. */
    val me: Author? = null,
    /** The own vote. Null until the server said it. */
    val viewer: GameViewer? = null,
    /** The person who made the game, once it is known how the two are related. */
    val creator: Author? = null,
    val rooms: LoadState<ImmutableList<Room>> = LoadState.Idle,
    val more: MoreGames = MoreGames(),
    val replies: RepliesState = RepliesState(GameDiscussion(id)),
    /** This game runs, in front or behind the page. */
    val isRunning: Boolean = false,
    /** This game runs and is minimized. */
    val isMinimized: Boolean = false,
    /** Any game is minimized, so its capsule takes the lower edge. */
    val hasCapsule: Boolean = false,
    /** The room this device sits in. */
    val currentRoom: String? = null,
    val isOnline: Boolean = true,
    val isRefreshing: Boolean = false,
    /** Bytes of the stored game on this device. Null when it is not stored. */
    val downloadSize: Long? = null,
    /** Where the page has to go now that it is there. */
    val destination: GameFocus? = null,
) {
    /** Shared by its creator with a private link: no votes, replies or bookmarks. */
    val isLink: Boolean get() = GameID.isLink(id)
    val isGone: Boolean get() = phase == GamePagePhase.Gone
    val isMember: Boolean get() = me != null
    val isCreator: Boolean get() = me != null && (viewer?.isCreator == true || me.id == game?.creatorProfile?.id)

    val vote: Int? get() = viewer?.rating
    val canRate: Boolean get() = isMember && !isLink && viewer != null && !isCreator

    /** Somebody else's game in the Store can be the start of an own one. */
    val canRemix: Boolean get() = !isLink && !isCreator
    val canManage: Boolean get() = !isLink && isCreator
    val canReport: Boolean get() = !isCreator

    val playAction: PlayAction
        get() =
            when {
                isMinimized -> PlayAction.Back
                isMember || game?.allowsGuests == true -> PlayAction.Play
                else -> PlayAction.SignIn
            }

    fun action(room: Room): RoomAction? = game?.let { RoomAction.of(room, it, isMember = isMember, isInside = room.id == currentRoom) }
}

sealed interface GamePageIntent {
    /** The page came on screen or left it. Nothing is asked for while nobody looks. */
    data class Watch(
        val isOn: Boolean,
    ) : GamePageIntent

    /** What the link or card that opened the page asked for. */
    data class Arrive(
        val focus: GameFocus,
    ) : GamePageIntent

    /** The page is where [GamePageState.destination] asked it to go. */
    data object Arrived : GamePageIntent

    data object Refresh : GamePageIntent

    data object Retry : GamePageIntent

    data object RetryRooms : GamePageIntent

    data object Play : GamePageIntent

    data object ToggleSaved : GamePageIntent

    /** Null takes the vote back. */
    data class Rate(
        val stars: Int?,
    ) : GamePageIntent

    data object TogglePinned : GamePageIntent

    data object RemoveDownload : GamePageIntent

    data class Replies(
        val intent: RepliesIntent,
    ) : GamePageIntent
}

/** What happens once. The page puts it into words and movement. */
sealed interface GamePageEffect {
    /** Goes on with [then] after the sign-in. */
    data class SignIn(
        val reason: SignInReason,
        val then: GamePageIntent,
    ) : GamePageEffect

    /** The creator released a new version while the page was open. */
    data object Updated : GamePageEffect

    data class Saved(
        val isOn: Boolean,
    ) : GamePageEffect

    data class SaveFailed(
        val error: AppError,
    ) : GamePageEffect

    data class RateFailed(
        val error: AppError,
    ) : GamePageEffect

    data class Pinned(
        val isOn: Boolean,
    ) : GamePageEffect

    data class PinFailed(
        val error: AppError,
    ) : GamePageEffect

    /** False when the files are still there, because the game runs. */
    data class DownloadRemoved(
        val isGone: Boolean,
    ) : GamePageEffect

    data class Replies(
        val notice: RepliesNotice,
    ) : GamePageEffect
}
