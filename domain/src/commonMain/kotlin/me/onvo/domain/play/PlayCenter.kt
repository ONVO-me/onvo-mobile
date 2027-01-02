package me.onvo.domain.play

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import me.onvo.domain.games.PersonalLinkSpot

/** How to open a game. */
data class PlayRequest(
    val gameId: String,
    val entry: PlayEntry = PlayEntry.Solo,
    /**
     * A private build of the creator's own. It runs alone, does not count as a play and has
     * saves of its own.
     */
    val previewVersion: Int? = null,
    /** Personal link spot for an interactive game (null [PersonalLinkSpot.id] means create one). */
    val link: PersonalLinkSpot? = null,
    /** Forces reloading the game card from the network before opening (e.g. after an outdated-build 409). */
    val fresh: Boolean = false,
)

sealed interface PlayEntry {
    /** Start playing alone. Rooms are offered inside the player. */
    data object Solo : PlayEntry

    data class Join(
        val roomId: String,
        val options: RoomJoinOptions = RoomJoinOptions(),
    ) : PlayEntry

    data class Create(
        val options: RoomOptions,
    ) : PlayEntry
}

data class RoomJoinOptions(
    val code: String? = null,
    val spectator: Boolean = false,
    val anonymous: Boolean = false,
    /** What a guest or a hidden player wants to be called here. See [RoomNickname]. */
    val guestName: String? = null,
)

/** What the host chose for a new room. Null leaves the choice to the server. */
data class RoomOptions(
    val name: String,
    val capacity: Int? = null,
    val listed: Boolean = true,
    val requiresApproval: Boolean = false,
    val code: String? = null,
    val allowGuests: Boolean = true,
    /** ISO 3166-1 alpha-2. Empty lets everyone in. */
    val allowedCountries: List<String> = emptyList(),
    val anonymous: Boolean = false,
    /** What a hidden host wants to be called here. See [RoomNickname]. */
    val guestName: String? = null,
    val chat: Boolean = true,
    /** Null when the plan of the host is unknown or has no voice. The server decides then. */
    val voice: Boolean? = null,
    /** People in the room can write to each other alone. */
    val direct: Boolean = true,
)

enum class PlayStage {
    None,
    FullScreen,

    /** The room and voice go on. A game played alone is paused and can come back at once. */
    Minimized,
}

/** What the rest of the app may know about the running game. */
data class NowPlaying(
    val gameId: String,
    val title: String,
    val imageUrl: String?,
    /** The room this device sits in. */
    val roomId: String? = null,
    val roomName: String? = null,
    /** This person may end the room for everybody. */
    val isHost: Boolean = false,
    val people: Int = 0,
    /** Null without voice. */
    val isMicOn: Boolean? = null,
    val isReconnecting: Boolean = false,
)

/** A room this device was in when the app ended without leaving it. */
data class ReturnableRoom(
    val gameId: String,
    val roomId: String,
    val roomName: String,
    /** The room waits for its host, which is this player. */
    val isHost: Boolean,
)

/**
 * Owns the one running game. It lives above the tabs, so the game, its room and its voice
 * survive navigation, minimizing and the app going to the background.
 */
interface PlayCenter {
    val stage: StateFlow<PlayStage>
    val nowPlaying: StateFlow<NowPlaying?>

    /** Opening this would end the room the player is in. The shell asks first. */
    val pendingSwitch: StateFlow<PlayRequest?>

    /**
     * How entering a room goes. Sheets that lead into a room follow it while the player stays
     * minimized. The seat is there once [nowPlaying] names the room.
     *
     * [open] and [confirmSwitch] set it before they return, so a new try never shows how the last
     * one ended.
     */
    val roomEntry: StateFlow<RoomEntryStatus>

    /** The system ended the app while the player sat in a room, and the room is still there. */
    val returnable: StateFlow<ReturnableRoom?> get() = NoReturnableRoom

    /** Goes back to [returnable]. */
    fun takeSeatBack() = Unit

    /** The player does not want to go back. */
    fun forgetSeat() = Unit

    fun open(request: PlayRequest)

    fun confirmSwitch()

    fun cancelSwitch()

    fun minimize()

    fun expand()

    /** Leaves the room and ends the game. */
    fun close()

    /** Takes the request to enter a room back. The game stays open. */
    fun cancelRoomEntry()

    /** Leaves the room and keeps the game. Returns once this device has no seat any more. */
    suspend fun leaveRoom()

    /**
     * Ends the room this device hosts, for everybody.
     *
     * @return false when it is still open.
     */
    suspend fun endRoom(): Boolean

    /** Brings the player up with the invitation to the current room. */
    fun showInvite()

    fun setMicOn(isOn: Boolean)

    /**
     * Downloads the files of a game that will probably be played next. Not over a metered network, and
     * not again after the player removed them with [removeDownload].
     */
    fun prefetch(gameId: String)

    /**
     * Lazily warms up the game runtime (scripts and WebView renderer process) during idle time once
     * the user enters a game surface, without impacting app cold-start or non-gaming RAM.
     */
    fun warmUp() = Unit

    /** Bytes the live release of a game takes on this device, null when it is not stored. Follows every change. */
    fun downloadSize(gameId: String): Flow<Long?> = flowOf(null)

    /**
     * Removes the files of a game. Its saves stay.
     *
     * @return false when they are still there, because the game runs.
     */
    suspend fun removeDownload(gameId: String): Boolean = false
}

private val NoReturnableRoom = MutableStateFlow<ReturnableRoom?>(null)

fun PlayCenter.play(gameId: String) = open(PlayRequest(gameId))

fun PlayCenter.join(
    roomId: String,
    gameId: String,
    options: RoomJoinOptions = RoomJoinOptions(),
) = open(PlayRequest(gameId, PlayEntry.Join(roomId, options)))

fun PlayCenter.createRoom(
    options: RoomOptions,
    gameId: String,
) = open(PlayRequest(gameId, PlayEntry.Create(options)))

fun PlayCenter.openLink(
    spot: PersonalLinkSpot,
    fresh: Boolean = false,
) = open(PlayRequest(spot.game, link = spot, fresh = fresh))
