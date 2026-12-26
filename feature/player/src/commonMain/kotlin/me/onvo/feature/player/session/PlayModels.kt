package me.onvo.feature.player.session

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.serialization.Serializable
import me.onvo.core.error.AppError
import me.onvo.design.icons.OnvoIcon
import me.onvo.play.contract.GraphicsValue
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.RoomWait

/** Why a game is not running. */
enum class PlayFailure {
    /** No connection, and this game is not stored on the device. */
    Offline,

    /** Removed, unpublished, or the link no longer works. */
    Missing,
    Region,
    SignIn,

    /** The phone has no room for this game. */
    StorageFull,

    /** The game's own code did not start in time. */
    StartFailed,

    /** It ran, then its page stopped. */
    Stopped,

    /** The play service or the download failed. */
    Service,
    ;

    companion object {
        fun of(error: Throwable): PlayFailure = when (error) {
            is PlayFailureException -> error.failure
            is PlayError ->
                when (error.code) {
                    "storage_full" -> StorageFull
                    "missing" -> Missing
                    "offline", "timeout" -> of(error.status, isOffline = true)
                    else -> of(error.status, isOffline = false)
                }
            else -> Service
        }

        fun of(error: AppError): PlayFailure = when (error) {
            is AppError.Network.NoConnection, is AppError.Network.Timeout -> Offline
            is AppError.Network.RegionBlocked -> Region
            is AppError.Local.DiskFull -> StorageFull
            is AppError.Auth, is AppError.Local.NotFound -> Missing
            is AppError.Network.ClientError -> of(error.statusCode, isOffline = false)
            else -> of(error.refusal?.status, isOffline = false)
        }

        private fun of(
            status: Int?,
            isOffline: Boolean,
        ): PlayFailure = when {
            status in setOf(401, 403, 404) -> Missing
            status == 451 -> Region
            status == null && isOffline -> Offline
            else -> Service
        }
    }
}

class PlayFailureException(
    val failure: PlayFailure,
) : Exception(failure.name)

/** How far the game is. */
sealed interface PlayPhase {
    /** Fraction downloaded, when known. Null while connecting or starting. */
    data class Preparing(
        val progress: Double? = null,
    ) : PlayPhase

    data object Running : PlayPhase

    data class Failed(
        val failure: PlayFailure,
    ) : PlayPhase
}

/** Entering a room, from the tap to the first frame of the room. */
sealed interface RoomEntryState {
    data object Idle : RoomEntryState

    data class Entering(
        val creating: Boolean,
    ) : RoomEntryState

    data class Waiting(
        val wait: RoomWait,
    ) : RoomEntryState

    val isBusy: Boolean get() = this != Idle
}

/** The host left on purpose or by accident and may still take the seat back. */
data class HostReturn(
    val roomID: String,
    /** UTC milliseconds. */
    val deadline: Long,
    /** The player themselves was the host and can return with one tap. */
    val isMine: Boolean,
)

/** How a room ended when the player did not choose to leave. */
data class RoomEnding(
    val roomID: String,
    val name: String,
    /** The service's word for it, such as `kicked`, `host_timeout` or `reconnect_failed`. */
    val reason: String,
)

/** A short message inside the player. The player shows it, not the app-wide toast. */
class PlayNotice(
    val text: String,
    val icon: OnvoIcon? = null,
    val tone: Tone = Tone.Info,
    val action: Action? = null,
) {
    enum class Tone { Info, Good, Bad }

    /** One button that leads to what the message is about. */
    class Action(
        val title: String,
        val run: () -> Unit,
    )

    /** Time to read it, and with a button time to reach it. That takes longer without looking. */
    fun stay(isScreenReaderOn: Boolean): Duration = when {
        action == null -> 3200.milliseconds
        isScreenReaderOn -> 30.seconds
        else -> 8.seconds
    }
}

/** What is open above the game. There is only one at a time, and the game has no focus meanwhile. */
sealed interface PlayerPanel {
    data object Room : PlayerPanel

    data object Chat : PlayerPanel

    data object Settings : PlayerPanel

    data class Profile(
        val seat: String,
    ) : PlayerPanel

    /** The invitation to the current room, opened from the controls. */
    data object Invite : PlayerPanel

    /** What ONVO Plus adds to rooms. */
    data object Plus : PlayerPanel
}

/** Choices that stay on this device, per game. */
@Serializable
data class PlaySettings(
    val sound: Boolean = true,
    /** Camera direction, 1 is the game's own and -1 inverts it. Games receive only the sign. */
    val lookX: Double = 1.0,
    val lookY: Double = 1.0,
    /** Quality choices the game offers, by its own names. */
    val graphics: Map<String, GraphicsValue> = emptyMap(),
)

/** What the system says about the app. */
enum class AppState { Active, Inactive, Background }
