package me.onvo.play.voice

import kotlin.math.ln

/**
 * Turns the energy of the microphone into a calm movement for the eye: up at once, down slowly,
 * and still in a quiet room.
 */
internal class VoiceLevel {
    var value = 0.0
        private set

    /** @param energy root mean square of the samples, 0 to 1. */
    fun hear(energy: Double) {
        value = maxOf(loudness(energy), value - Release, 0.0)
    }

    fun reset() {
        value = 0.0
    }

    private companion object {
        /** The same floor and ceiling as the steps of the browser player. */
        const val Floor = 0.009
        const val Ceiling = 0.14

        /** From full to nothing in four reports, about a third of a second. */
        const val Release = 0.25

        fun loudness(energy: Double): Double = if (energy > Floor) minOf(1.0, ln(energy / Floor) / ln(Ceiling / Floor)) else 0.0
    }
}
