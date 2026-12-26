package me.onvo.core.paging

/**
 * Changes made on the device that a slower response must not undo.
 *
 * Every request remembers when it started. A change that was not yet confirmed at that moment
 * wins over the response. A change confirmed earlier is already part of it.
 */
class PagedEdits<T>(
    private val id: (T) -> Any,
) {
    sealed interface Change<out T> {
        data class Replaced<T>(
            val item: T,
        ) : Change<T>

        data class Inserted<T>(
            val item: T,
        ) : Change<T>

        data object Removed : Change<Nothing>
    }

    private class Edit<T>(
        /** When it was made. Tells a newer change of the same row from this one. */
        val madeAt: Int,
        val change: Change<T>,
        /** Null while the request that confirms it is running. */
        var confirmedAt: Int? = null,
    )

    private val edits = mutableMapOf<Any, Edit<T>>()

    /** Start times of the page requests in flight. */
    private val requests = mutableSetOf<Int>()

    /** Counts events. Only their order matters. */
    private var clock = 0

    fun beginRequest(): Int = (++clock).also(requests::add)

    fun endRequest(start: Int) {
        requests.remove(start)
        forgetSettled()
    }

    /** Returns a mark for [confirm] and [undo]. */
    fun record(
        change: Change<T>,
        id: Any,
    ): Int {
        val now = ++clock
        edits[id] = Edit(now, change)
        return now
    }

    fun confirm(
        id: Any,
        mark: Int,
    ) {
        val edit = edits[id]?.takeIf { it.madeAt == mark } ?: return
        edit.confirmedAt = ++clock
        forgetSettled()
    }

    /** False when a newer change of the same row replaced this one, which then stays. */
    fun undo(
        id: Any,
        mark: Int,
    ): Boolean {
        if (edits[id]?.madeAt != mark) return false
        edits.remove(id)
        return true
    }

    /** Rows of a response that started at [start], with the changes it could not know. */
    fun applied(
        rows: List<T>,
        start: Int,
    ): List<T> = rows.mapNotNull { row ->
        when (val change = pending(id(row), start)) {
            is Change.Replaced -> change.item
            is Change.Inserted -> change.item
            Change.Removed -> null
            null -> row
        }
    }

    fun isInserted(
        id: Any,
        start: Int,
    ): Boolean = pending(id, start) is Change.Inserted

    private fun pending(
        id: Any,
        start: Int,
    ): Change<T>? {
        val edit = edits[id] ?: return null
        val confirmedAt = edit.confirmedAt
        return if (confirmedAt != null && confirmedAt < start) null else edit.change
    }

    /** A confirmed change matters only to requests that started before it. */
    private fun forgetSettled() {
        val oldest = requests.minOrNull() ?: Int.MAX_VALUE
        edits.values.removeAll { edit -> edit.confirmedAt?.let { it <= oldest } ?: false }
    }
}
