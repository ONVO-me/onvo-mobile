package me.onvo.feature.stories.viewer

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList

/** Everything that holds the picture. It goes on when the last reason is gone. */
enum class StoryPause {
    /** The button. Only the button takes it back. */
    Button,
    Hold,
    Drag,

    /** One of the sheets of the viewer. */
    Sheet,

    /** A question before something is deleted or somebody is blocked. */
    Question,
    Writing,
    Sending,

    /** The app is not in front. */
    Inactive,

    /** Something else lies over the viewer. */
    Covered,

    /** A screen reader takes the time it needs. */
    ScreenReader,
}

/** One story in the order, and whose it is. Stories of one person stand next to each other. */
@Immutable
data class StoryStop(
    val id: String,
    val person: String,
)

/**
 * Plays a fixed list of stories: which one is on, how far it is, and what holds it.
 *
 * The order never changes while it plays. Liking or seeing a story moves it in the row, and that
 * must not decide what comes next.
 *
 * It is a value. Every step answers with the next one, and [Rules] say what the rest of the app
 * knows about the stories at that moment. All times come from a clock that no change of the date
 * can move.
 */
@Immutable
data class StoryPlayback(
    val order: ImmutableList<StoryStop> = persistentListOf(),
    val index: Int = 0,
    /** After the last story. The viewer closes. */
    val isOver: Boolean = false,
    val pauses: PersistentSet<StoryPause> = persistentSetOf(),
    /** The picture can be seen, or there is none to wait for. */
    val isReady: Boolean = false,
    /** Another number is another stretch of time without a pause, which needs a new timer. */
    val run: Int = 0,
    /** How long the current story plays in milliseconds (photos use [LENGTH]; videos use their clip duration). */
    val durationMs: Long = LENGTH,
    private val played: Long = 0,
    private val startedAt: Long? = null,
) {
    /** What decides where a step leads. */
    interface Rules {
        /** Stories that ended or belong to somebody who was just blocked. */
        fun skips(id: String): Boolean = false

        fun isSeen(id: String): Boolean = false

        /** Duration of [id] in milliseconds. Video stories override [LENGTH]. */
        fun lengthOf(id: String): Long = LENGTH

        companion object {
            val None = object : Rules {}
        }
    }

    val current: String get() = order[index].id
    val person: String get() = order[index].person
    val isRunning: Boolean get() = startedAt != null

    // Around the current story

    /** The one after this, and the one after that, for loading their pictures. */
    fun upcoming(rules: Rules): List<String> = order
        .subList(index + 1, order.size)
        .asSequence()
        .map { it.id }
        .filterNot(rules::skips)
        .take(2)
        .toList()

    fun previous(rules: Rules): String? = order.subList(0, index).lastOrNull { !rules.skips(it.id) }?.id

    /** The stories of the person on screen: one bar for each. */
    val series: List<String> get() = seriesOf(index)

    val placeInSeries: Int get() = series.indexOf(current)

    /** The bars of the story at [id], which may be the neighbour that slides in. */
    fun seriesOf(id: String): List<String> = order.indexOfFirst { it.id == id }.let { if (it < 0) listOf(id) else seriesOf(it) }

    private fun seriesOf(place: Int): List<String> {
        val someone = order[place].person
        var from = place
        while (from > 0 && order[from - 1].person == someone) from--
        var to = place
        while (to < order.lastIndex && order[to + 1].person == someone) to++
        return order.subList(from, to + 1).map { it.id }
    }

    // Time

    fun elapsed(now: Long): Long = played + (startedAt?.let { (now - it).coerceAtLeast(0) } ?: 0)

    /** From 0 to 1. */
    fun progress(now: Long): Float = (elapsed(now).toFloat() / durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)

    fun remaining(now: Long): Long = (durationMs - elapsed(now)).coerceAtLeast(0)

    fun withDuration(ms: Long): StoryPlayback = if (ms == durationMs) this else copy(durationMs = ms.coerceAtLeast(1L))

    /** The picture is visible or failed. Before that no time passes. */
    fun ready(
        id: String,
        now: Long,
    ): StoryPlayback = if (id != current || isReady) this else copy(isReady = true).settled(now)

    /** The picture loads once more, so its time stands still until it is there. */
    fun waiting(now: Long): StoryPlayback = if (!isReady) this else copy(isReady = false).settled(now)

    fun set(
        pause: StoryPause,
        isOn: Boolean,
        now: Long,
    ): StoryPlayback = when {
        isOn == (pause in pauses) -> this
        isOn -> copy(pauses = pauses.add(pause)).settled(now)
        else -> copy(pauses = pauses.remove(pause)).settled(now)
    }

    private fun settled(now: Long): StoryPlayback {
        val runs = isReady && pauses.isEmpty() && !isOver
        return when {
            runs == isRunning -> this
            runs -> copy(startedAt = now, run = run + 1)
            else -> copy(played = elapsed(now), startedAt = null, run = run + 1)
        }
    }

    // Moving

    fun next(
        now: Long,
        rules: Rules,
    ): StoryPlayback = placeAfter(rules)?.let { goTo(it, now, rules) } ?: over(now)

    /** On the first story it starts again. */
    fun back(
        now: Long,
        rules: Rules,
    ): StoryPlayback = placeBefore(rules)?.let { goTo(it, now, rules) } ?: restart(now)

    /** A swipe leaves the person on screen, however many stories are left. */
    fun nextPerson(
        now: Long,
        rules: Rules,
    ): StoryPlayback = placeOfNextPerson(rules)?.let { goTo(it, now, rules) } ?: over(now)

    /** Before the first person there is nobody, so the story starts again. */
    fun previousPerson(
        now: Long,
        rules: Rules,
    ): StoryPlayback = placeOfPreviousPerson(rules)?.let { goTo(it, now, rules) } ?: restart(now)

    /** Where [next] leads, so that the picture can be there before. */
    fun peekNext(rules: Rules): StoryStop? = placeAfter(rules)?.let(order::get)

    fun peekBack(rules: Rules): StoryStop? = placeBefore(rules)?.let(order::get)

    fun peekNextPerson(rules: Rules): StoryStop? = placeOfNextPerson(rules)?.let(order::get)

    fun peekPreviousPerson(rules: Rules): StoryStop? = placeOfPreviousPerson(rules)?.let(order::get)

    private fun placeAfter(rules: Rules): Int? {
        val next = (index + 1..order.lastIndex).firstOrNull { !rules.skips(order[it].id) } ?: return null
        return if (order[next].person == person) next else startFrom(next, rules)
    }

    private fun placeBefore(rules: Rules): Int? = (index - 1 downTo 0).firstOrNull { !rules.skips(order[it].id) }

    private fun placeOfNextPerson(rules: Rules): Int? = (index + 1..order.lastIndex)
        .firstOrNull { order[it].person != person && !rules.skips(order[it].id) }
        ?.let { startFrom(it, rules) }

    private fun placeOfPreviousPerson(rules: Rules): Int? {
        val last = (index - 1 downTo 0).firstOrNull { order[it].person != person && !rules.skips(order[it].id) } ?: return null
        var first = last
        while (first > 0 && order[first - 1].person == order[last].person) first--
        return startFrom((first..last).first { !rules.skips(order[it].id) }, rules)
    }

    /** Somebody new starts after what was seen already. */
    private fun startFrom(
        first: Int,
        rules: Rules,
    ): Int {
        val someone = order[first].person
        return (first..order.lastIndex)
            .asSequence()
            .takeWhile { order[it].person == someone }
            .filterNot { rules.skips(order[it].id) }
            .firstOrNull { !rules.isSeen(order[it].id) } ?: first
    }

    private fun goTo(
        place: Int,
        now: Long,
        rules: Rules,
    ): StoryPlayback = fresh(place, isReady = false, durationMs = rules.lengthOf(order[place].id)).settled(now)

    private fun restart(now: Long): StoryPlayback = fresh(index, isReady, durationMs = durationMs).settled(now)

    /** What belonged to the last picture is gone. A finger, an unsent answer and a closed app stay. */
    private fun fresh(
        place: Int,
        isReady: Boolean,
        durationMs: Long,
    ): StoryPlayback =
        copy(
            index = place,
            isReady = isReady,
            durationMs = durationMs.coerceAtLeast(1L),
            played = 0,
            startedAt = null,
            run = run + 1,
            pauses = pauses.remove(StoryPause.Drag),
        )

    private fun over(now: Long): StoryPlayback = copy(isOver = true).settled(now)

    companion object {
        /** How long a story stays, in milliseconds. */
        const val LENGTH = 7_600L

        /** A story that is not in the order plays alone. */
        fun of(
            order: List<StoryStop>,
            start: String,
            durationMs: Long = LENGTH,
        ): StoryPlayback {
            val place = order.indexOfFirst { it.id == start }
            return if (place < 0) {
                StoryPlayback(persistentListOf(StoryStop(start, start)), durationMs = durationMs.coerceAtLeast(1L))
            } else {
                StoryPlayback(order.toImmutableList(), place, durationMs = durationMs.coerceAtLeast(1L))
            }
        }
    }
}
