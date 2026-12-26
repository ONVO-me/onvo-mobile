package me.onvo.feature.player.voice

/** Where the voices of a room come out. */
enum class AudioRoute {
    /** Radio headphones, hearing aids included. The system stops the good sound for their microphone. */
    Bluetooth,

    /** A cable, whatever plug it has. */
    Headphones,
    Speaker,
}

/** One output of the phone. */
data class AudioOutput(
    val route: AudioRoute,
    val name: String?,
)

/** The one the system uses for games and music: radio before a cable, and the speaker last. */
fun List<AudioOutput>.current(): AudioOutput = minByOrNull { it.route.ordinal } ?: AudioOutput(AudioRoute.Speaker, name = null)

/**
 * Knows whether something more important than the game has the audio.
 *
 * The voices of a room play like the sound of the game. Another app with music does not stop
 * them, and the page itself may ask for the audio at any time, so losing the audio focus says
 * nothing. What counts is the mode of the phone: it rings, or somebody is on a call.
 */
class CallWatch(
    private val now: () -> Long,
) {
    /** What the mode of the phone means. */
    enum class Mode {
        /** Nobody needs the audio, or only this app. */
        Free,

        /** A call, or the ring before it. */
        Call,
    }

    sealed interface Change {
        data object Interrupted : Change

        data class Resumed(
            val afterMillis: Long,
        ) : Change
    }

    private var since: Long? = null
    val isInterrupted: Boolean get() = since != null

    fun follow(mode: Mode): Change? {
        val start = since
        return when {
            mode == Mode.Call && start == null -> {
                since = now()
                Change.Interrupted
            }
            mode == Mode.Free && start != null -> {
                since = null
                Change.Resumed(now() - start)
            }
            else -> null
        }
    }

    fun reset() {
        since = null
    }
}
