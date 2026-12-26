package me.onvo.core.paging

/** How rows of different pages come together. */
internal class PagedRows<T>(
    private val id: (T) -> Any,
) {
    fun unique(rows: List<T>): List<T> = rows.distinctBy(id)

    /** The rows that are not in [old], each once. */
    fun new(
        rows: List<T>,
        old: List<T>,
    ): List<T> {
        val seen = old.mapTo(HashSet(), id)
        return rows.filter { seen.add(id(it)) }
    }

    /**
     * A fresh first page, followed by the rows below it that were loaded before.
     *
     * The two fit together when they share a row. Without one, too much is new in between and
     * the list starts over with the fresh page. [next] is where the old rows ended.
     */
    fun join(
        page: Page<T>,
        old: List<T>,
        keepsRest: Boolean,
        next: String?,
        edits: PagedEdits<T>,
        start: Int,
    ): Page<T> {
        // Added here, and not known to the server yet when it answered.
        fun isLocal(row: T) = edits.isInserted(id(row), start)

        val fresh = unique(edits.applied(page.items, start))
        val places = HashMap<Any, Int>()
        old.forEachIndexed { index, row -> places.getOrPut(id(row)) { index } }
        val anchor = fresh.asReversed().firstNotNullOfOrNull { places[id(it)] }

        val top = new(old.take(anchor ?: old.size).filter(::isLocal), fresh) + fresh
        var below = new(old.drop(anchor?.plus(1) ?: old.size), top)
        // Without a following page the fresh one is the whole list, and other rows are gone.
        if (!keepsRest || page.next == null) below = below.filter(::isLocal)

        val kept = below.count { !isLocal(it) }
        if (kept == 0) return Page(top + below, page.next)
        // Starting too early only repeats rows, which are dropped. Too late would skip some.
        val end = if (Offsets.readOrNull(next) != null) Offsets.cursor(fresh.size + kept) else next
        return Page(top + below, end)
    }
}
