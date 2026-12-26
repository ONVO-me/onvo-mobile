package me.onvo.data.session

import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.TimeSource
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult

/**
 * Things a person switches back and forth, such as likes.
 *
 * Every tap shows at once. The server hears of one state at a time, the last tap wins, and a
 * refusal puts back what the server has. It goes on when the screen is left, and ends with the login.
 */
internal class Switches<K : Any>(
    private val scope: CoroutineScope,
    /** Quick fingers settle first, so that they do not use up what the server allows. */
    private val pause: Duration = Duration.ZERO,
    private val clock: TimeSource.WithComparableMarks = TimeSource.Monotonic,
    private val send: suspend (K, Boolean) -> EmptyResult<AppError>,
    /** Draw this one again, as [wanted] says. */
    private val changed: (K) -> Unit,
) {
    private data class Entry(
        val wanted: Boolean,
        val confirmed: Boolean,
        val settledAt: ComparableTimeMark,
        val isSending: Boolean = false,
    )

    private val entries = MutableStateFlow<PersistentMap<K, Entry>>(persistentMapOf())

    fun wanted(key: K): Boolean? = entries.value[key]?.wanted

    fun isBusy(key: K): Boolean = entries.value[key]?.isSending == true

    /**
     * @param was what the loaded row says.
     * @param failed the switch went back to what it was.
     */
    fun set(
        key: K,
        was: Boolean,
        failed: (AppError) -> Unit,
        next: (Boolean) -> Boolean,
    ) {
        var isIdle = false
        entries.update { all ->
            val entry = all[key] ?: Entry(was, was, clock.markNow())
            isIdle = !entry.isSending
            all.put(key, entry.copy(wanted = next(entry.wanted), isSending = true))
        }
        changed(key)
        if (isIdle) scope.launch { settle(key, failed) }
    }

    private suspend fun settle(
        key: K,
        failed: (AppError) -> Unit,
    ) {
        while (true) {
            untilAccountChanges {
                delay(pause)
                AppResult.success(Unit)
            } ?: return
            val target = nextTarget(key) ?: return
            val answer = untilAccountChanges { send(key, target) } ?: return
            when (answer) {
                is AppResult.Success -> change(key) { it.copy(confirmed = target) }

                is AppResult.Failure -> {
                    // After another tap the failure is about a state nobody wants any more.
                    var isWanted = false
                    change(key) {
                        isWanted = it.wanted == target
                        if (isWanted) it.copy(wanted = it.confirmed) else it
                    }
                    if (isWanted) failed(answer.error)
                }
            }
        }
    }

    /** What to send next. Null ends the sending, in one step with the look at the last tap. */
    private fun nextTarget(key: K): Boolean? {
        var target: Boolean? = null
        entries.update { all ->
            val entry = all[key]
            target = entry?.wanted?.takeIf { it != entry.confirmed }
            if (entry == null || target != null) all else all.put(key, entry.copy(isSending = false, settledAt = clock.markNow()))
        }
        return target
    }

    fun now(): ComparableTimeMark = clock.markNow()

    /** The server said this in an answer that was asked for at [askedAt]. Older news than the last tap is ignored. */
    fun learn(
        key: K,
        value: Boolean,
        askedAt: ComparableTimeMark,
    ) {
        if (key !in entries.value) return
        change(key) { if (it.isSending || it.settledAt >= askedAt) it else it.copy(wanted = value, confirmed = value) }
    }

    private fun change(
        key: K,
        edit: (Entry) -> Entry,
    ) {
        entries.update { all -> all[key]?.let { all.put(key, edit(it)) } ?: all }
        changed(key)
    }

    fun clear() {
        entries.value = persistentMapOf()
    }
}
