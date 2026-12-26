package me.onvo.data.games

import kotlinx.collections.immutable.toImmutableList
import me.onvo.domain.games.CommentList
import me.onvo.domain.games.GameComment

/** Changes of a list of comments. All of them are plain functions, so that they can be tested alone. */
internal object CommentRows {
    /**
     * The first page as it is now, with the rows below it that are loaded already. Without a row
     * in common nobody knows what lies between the two, so the list starts again.
     */
    fun refreshed(
        old: CommentList,
        head: List<GameComment>,
        hasMore: Boolean,
    ): CommentList {
        val last = head.lastOrNull()?.let { row -> old.items.indexOfFirst { it.id == row.id } } ?: -1
        val known = head.mapTo(HashSet()) { it.id }
        val tail = if (hasMore && last >= 0) old.items.drop(last + 1).filter { it.id !in known } else emptyList()
        return CommentList(
            items = (head + tail).toImmutableList(),
            isLoaded = true,
            hasMore = if (tail.isEmpty()) hasMore else old.hasMore,
        )
    }

    fun appended(
        old: CommentList,
        page: List<GameComment>,
        hasMore: Boolean,
        /** Replies stand in the order they were written. An own one can be here before older ones are loaded. */
        isThread: Boolean = false,
    ): CommentList {
        val known = old.items.mapTo(HashSet()) { it.id }
        val items = old.items + page.filter { known.add(it.id) }
        return old.copy(
            items = (if (isThread) items.sortedBy { it.id.toLongOrNull() ?: Long.MAX_VALUE } else items).toImmutableList(),
            isLoaded = true,
            isLoadingMore = false,
            hasMore = hasMore,
            error = null,
        )
    }

    fun CommentList.change(
        id: String,
        edit: (GameComment) -> GameComment,
    ): CommentList =
        if (items.none { it.id == id }) this else copy(items = items.map { if (it.id == id) edit(it) else it }.toImmutableList())

    fun CommentList.without(id: String): CommentList = copy(items = items.filter { it.id != id }.toImmutableList())
}
