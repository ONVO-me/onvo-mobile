package me.onvo.play.contract

/** Size of the game and the parts covered by the device or the player's controls, in CSS pixels. */
data class GameViewport(
    val width: Double,
    val height: Double,
    val insets: Insets = Insets(),
    val layout: PlayGame.Layout,
    val fullscreen: Boolean = true,
    /** The player's controls are tucked away. */
    val collapsed: Boolean = false,
) {
    data class Insets(
        val top: Double = 0.0,
        val right: Double = 0.0,
        val bottom: Double = 0.0,
        val left: Double = 0.0,
    )
}

/** Part of the shared interface a game can ask for. The player still decides what to do there. */
sealed interface GamePanelRequest {
    data object Room : GamePanelRequest

    data object Chat : GamePanelRequest

    data class Profile(
        val seat: String,
    ) : GamePanelRequest
}

/** What a `GameSession` tells the app. The page gets its own messages through `GameSession.page`. */
sealed interface SessionEvent {
    /** The game mounted. [graphics] lists the quality switches it offers. */
    data class Ready(
        val hasLook: Boolean,
        val graphics: List<String>,
    ) : SessionEvent

    /** The game's own code failed to start. */
    data object Failed : SessionEvent

    data class Entering(
        val isEntering: Boolean,
    ) : SessionEvent

    data class Waiting(
        val wait: RoomWait,
    ) : SessionEvent

    /** The player has a seat. [created] is false after joining someone else's room. */
    data class Entered(
        val room: RoomSnapshot,
        val created: Boolean,
    ) : SessionEvent

    data class Room(
        val room: RoomSnapshot,
    ) : SessionEvent

    /** Back to solo. [reason] is null when the player chose to leave. [last] is the final state. */
    data class Left(
        val reason: String?,
        val last: RoomSnapshot?,
    ) : SessionEvent

    data class Chat(
        val message: RoomChatMessage,
    ) : SessionEvent

    data class Release(
        val notice: ReleaseNotice,
    ) : SessionEvent

    /** Seat positions in game units, at most every 80 ms, for voice that fades with distance. */
    data class Positions(
        val seats: Map<String, List<Double>>,
    ) : SessionEvent

    data class Panel(
        val request: GamePanelRequest,
    ) : SessionEvent

    /** Entering a room failed. */
    data class EntryFailed(
        val error: PlayError,
    ) : SessionEvent
}
