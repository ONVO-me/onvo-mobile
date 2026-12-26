package me.onvo.design.media

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** How a picture failed. */
internal enum class ImageFailure {
    /** Asking again soon can help: the server is busy or the connection broke. */
    Passing,

    /** The file is gone or is not a picture. */
    Lasting,

    /** Says nothing about the picture: a cancelled load, or no connection at all. */
    Neutral,
}

/**
 * Remembers addresses that failed, so that a broken picture is not requested again with every
 * scroll. Passing problems rest for seconds, missing files for minutes.
 */
internal class ImageFailures(
    private val clock: TimeSource = TimeSource.Monotonic,
) {
    private class Entry(
        val isPassing: Boolean,
        val count: Int,
        val retryAt: TimeMark,
    )

    private val lock = Mutex()
    private val entries = HashMap<String, Entry>()

    suspend fun isResting(url: String): Boolean = lock.withLock { entries[url]?.retryAt?.hasNotPassedNow() == true }

    suspend fun record(
        failure: ImageFailure,
        url: String,
    ) = lock.withLock {
        if (failure == ImageFailure.Neutral) return@withLock
        if (entries.size > MOST_ENTRIES) entries.entries.removeAll { it.value.retryAt.hasPassedNow() }
        val isPassing = failure == ImageFailure.Passing
        val count = (entries[url]?.count ?: 0) + 1
        val rest = if (isPassing) RESTS[min(count, RESTS.size) - 1] else MISSING_REST
        entries[url] = Entry(isPassing, count, clock.markNow() + rest)
    }

    suspend fun forget(url: String) = lock.withLock<Unit> { entries.remove(url) }

    suspend fun forgetAll() = lock.withLock { entries.clear() }

    /** How long a view that stays on screen waits before it asks again. Null when it should give up. */
    suspend fun retryDelay(url: String): Duration? = lock.withLock {
        val entry = entries[url] ?: return@withLock null
        if (!entry.isPassing || entry.count >= RESTS.size) null else (-entry.retryAt.elapsedNow()).coerceAtLeast(Duration.ZERO)
    }

    private fun min(
        a: Int,
        b: Int,
    ) = if (a < b) a else b

    private companion object {
        const val MOST_ENTRIES = 500
        val MISSING_REST = 10.minutes
        val RESTS = listOf(4.seconds, 15.seconds, 60.seconds)
    }
}
