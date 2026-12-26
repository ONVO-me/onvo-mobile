package me.onvo.play.voice

import kotlin.math.round
import me.onvo.play.session.SpatialMix

/** How loud every other seat is for this player. */
internal class VoiceMix {
    /** Hearing distance in game units. Without one everybody is equally loud. */
    var range: Double? = null
        set(value) {
            field = value
            if (value == null) distance.clear()
        }

    /** The player paused the room outside the app. */
    var isPaused = false

    var silenced: Set<String> = emptySet()
        private set

    /** What the player chose for single seats, on top of the distance. Seats at 1 are absent. */
    var chosen: Map<String, Double> = emptyMap()
        private set

    private val distance = mutableMapOf<String, Double>()

    /** Seats that are not simply as loud as they were sent. */
    val special: Set<String> get() = silenced + chosen.keys + distance.keys

    fun toggleSilence(seat: String) {
        silenced = if (seat in silenced) silenced - seat else silenced + seat
    }

    fun setVolume(
        volume: Double,
        seat: String,
    ) {
        if (volume.isNaN()) return
        val allowed = volume.coerceIn(VoiceDriver.volumeRange)
        chosen = if (allowed == 1.0) chosen - seat else chosen + (seat to allowed)
    }

    fun move(
        positions: Map<String, List<Double>>,
        listener: String,
        speakers: Set<String>,
    ) {
        val range = range ?: return
        for (seat in speakers) {
            val volume = SpatialMix.volume(positions[listener], positions[seat], range) ?: return
            distance[seat] = round(volume * Steps) / Steps
        }
    }

    fun volumes(speakers: Set<String>): Map<String, Double> = speakers.associateWith(::volume)

    private fun volume(seat: String): Double = if (isPaused || seat in silenced) 0.0 else (distance[seat] ?: 1.0) * (chosen[seat] ?: 1.0)

    private companion object {
        /** Steps nobody can hear, so that small movements do not reach the audio engine. */
        const val Steps = 64.0
    }
}
