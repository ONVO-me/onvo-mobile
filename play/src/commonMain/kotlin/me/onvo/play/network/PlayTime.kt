package me.onvo.play.network

import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

/** The clock and the dice behind every deadline and backoff, so that tests own both. */
interface PlayTime {
    /** Time since an arbitrary start. It goes on while the device sleeps. */
    fun now(): Duration

    /** Ends early only by cancellation. */
    suspend fun sleep(duration: Duration)

    /** From 0 up to 1. */
    fun random(): Double
}

object SystemTime : PlayTime {
    /** `delay` stands still while the device sleeps, so a long one looks at the clock in between. */
    private val glance = 10.seconds

    override fun now(): Duration = sleepProofNanos().nanoseconds

    override suspend fun sleep(duration: Duration) {
        val end = now() + duration
        while (true) {
            val left = end - now()
            if (left <= Duration.ZERO) return
            delay(minOf(left, glance))
        }
    }

    override fun random(): Double = Random.nextDouble()
}

/** A clock that goes on while the device sleeps. */
internal expect fun sleepProofNanos(): Long

/** Milliseconds as they come from the service. Anything that is not a sane number is null. */
internal fun durationOfMilliseconds(value: Double?): Duration? {
    if (value == null || !value.isFinite() || value >= 1e12 || value <= -1e12) return null
    return (value * 1000).toLong().microseconds
}

internal val Duration.inMilliseconds: Double get() = inWholeNanoseconds / 1e6
