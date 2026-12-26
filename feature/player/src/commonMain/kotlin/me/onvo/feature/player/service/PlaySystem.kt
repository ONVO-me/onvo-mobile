package me.onvo.feature.player.service

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import me.onvo.feature.player.session.AppState

/** The room that goes on outside the app, as the notification shows it. */
data class OngoingRoom(
    val gameId: String,
    val gameTitle: String,
    val artUrl: String?,
    /** Null while the player waits to get in. */
    val roomId: String?,
    val roomName: String?,
    val people: Int,
    /** Null while this seat has no microphone to use. */
    val isMicOn: Boolean?,
    /** The app holds the audio of the device for this room. */
    val hasVoice: Boolean,
    val isPaused: Boolean,
    val isReconnecting: Boolean,
    val isHost: Boolean,
)

/** What happens in the room while the player is outside the app. */
sealed interface RoomNews {
    /** Somebody waits at the door. Only people who may decide hear about it. */
    data class Request(
        val name: String,
        val room: String,
    ) : RoomNews

    /** The host let the player in. */
    data class Admitted(
        val room: String,
    ) : RoomNews

    data class Ended(
        val room: String,
    ) : RoomNews

    /** The room waits a minute for its host, who is this player. */
    data class HostAway(
        val room: String,
    ) : RoomNews
}

/** The buttons of a room that goes on outside the app. */
class RoomCommands(
    val onMic: (Boolean) -> Unit = {},
    /** Something else took the sound, and now the player wants it back. */
    val onListen: () -> Unit = {},
    val onLeave: () -> Unit = {},
)

/** What the running game needs from the system around it. Everything is called on the main thread. */
interface PlaySystem {
    val appState: StateFlow<AppState>

    /** A usable way to the internet appeared or moved, for example from Wi-Fi to cellular. */
    val networkChanges: Flow<Unit>
    val isOnline: StateFlow<Boolean>

    /** The system runs short of memory. */
    val memoryPressure: Flow<Unit>

    /** The user swiped the app away. */
    val taskRemoved: Flow<Unit>

    /** Nobody asked for a prefetch, so it costs neither data nor the last of the battery. */
    val allowsPrefetch: Boolean
    val isScreenReaderOn: Boolean

    /**
     * Keeps the room alive outside the app and shows it, or ends that with null. Called on every
     * change. A host hears in time when the system does not allow it any longer.
     */
    fun showRoom(room: OngoingRoom?)

    /** What the buttons next to that room do. */
    var commands: RoomCommands

    /** A notification of this phone. It never asks for permission. */
    fun tell(
        news: RoomNews,
        gameId: String,
        gameTitle: String,
        roomId: String?,
    )

    /** Back in the app everything is on the screen. */
    fun clearNews()

    /** The way back after the microphone was refused for good. */
    fun openAppSettings()
}

/** A system without background, notifications or network news. For the desktop and for tests. */
open class QuietPlaySystem : PlaySystem {
    override val appState = MutableStateFlow(AppState.Active)
    override val networkChanges: Flow<Unit> = emptyFlow()
    override val isOnline = MutableStateFlow(true)
    override val memoryPressure: Flow<Unit> = emptyFlow()
    override val taskRemoved: Flow<Unit> = emptyFlow()
    override val allowsPrefetch: Boolean = false
    override val isScreenReaderOn: Boolean = false

    override fun showRoom(room: OngoingRoom?) = Unit

    override var commands = RoomCommands()

    override fun tell(
        news: RoomNews,
        gameId: String,
        gameTitle: String,
        roomId: String?,
    ) = Unit

    override fun clearNews() = Unit

    override fun openAppSettings() = Unit
}
