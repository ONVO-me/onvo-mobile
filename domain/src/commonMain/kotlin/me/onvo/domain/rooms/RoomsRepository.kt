package me.onvo.domain.rooms

import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.state.LoadState
import me.onvo.domain.games.Game
import me.onvo.domain.play.RoomOptions

/**
 * Rooms seen from outside: finding them, opening one and looking after it. Playing in one
 * belongs to the player.
 *
 * The `live` flows ask again every few seconds, but only while somebody collects them. Collect
 * them with the lifecycle of the screen. Everybody who asks for the same thing shares one
 * request, and all of them slow down together when the server asks for fewer questions. What they
 * learn also goes into [Game.publicRooms] and [Game.playersOnline] of the shared game.
 */
interface RoomsRepository {
    /** The public rooms of a game as far as they are known, in the order for a list. */
    fun peek(game: String): ImmutableList<Room>?

    /** The public rooms of a game, kept fresh while collected. For a game page and for cards. */
    fun live(game: String): Flow<LoadState<ImmutableList<Room>>>

    /** One public room of a game, kept fresh while collected. "Not found" when the list lost it. */
    fun liveRoom(
        game: String,
        room: String,
    ): Flow<LoadState<Room>>

    /** Reads the public rooms of a game now. */
    suspend fun refresh(game: String): AppResult<ImmutableList<Room>, AppError>

    /**
     * The public rooms of up to 24 games in one request, in the order of the server. Null while
     * the server wants fewer questions and [isRefresh] says that rows are already on screen.
     */
    suspend fun directory(
        games: List<String>,
        isRefresh: Boolean = false,
    ): AppResult<ImmutableList<RoomEntry>?, AppError>

    /** Everything the room service tells this login about one room, private rooms too. */
    suspend fun check(
        game: Game,
        room: String,
    ): RoomCheck

    /** The public room a member is in, kept fresh while collected. Null when there is none to see. */
    fun liveRoomOf(member: String): Flow<ProfileRoom?>

    // Opening and looking after rooms

    /** What the plan of this member allows in a room of this game. */
    suspend fun benefits(game: String): AppResult<RoomBenefits, AppError>

    /** Holds the seat of the host for a short time. The player then enters it. */
    suspend fun prepare(
        game: String,
        options: RoomOptions,
    ): AppResult<PreparedRoom, AppError>

    /** Stops waiting for a free server. */
    suspend fun cancelQueue(game: String): EmptyResult<AppError>

    /** For the host and moderators of a room that this login has a seat in. */
    suspend fun roster(
        game: String,
        room: String,
    ): AppResult<RoomRoster, AppError>

    /** Closes a room for everybody. Only the host can, from their own seat. */
    suspend fun end(
        game: String,
        room: String,
    ): EmptyResult<AppError>

    // Rooms this app opened

    /** The rooms of this account that were opened here and may still be there. */
    val opened: StateFlow<ImmutableList<OpenedRoom>>

    fun remember(room: OpenedRoom)

    fun forget(room: String)

    /** Drops the rooms that are gone by now and gives the others. */
    suspend fun checkOpened(): ImmutableList<OpenedRoom>

    /** The code of a room this app opened, for its invitation. Never stored and never in a link. */
    fun code(room: String): String?

    fun keepCode(
        room: String,
        code: String,
    )
}
