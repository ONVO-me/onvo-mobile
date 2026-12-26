package me.onvo.feature.thread

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.domain.posts.PendingReply
import me.onvo.domain.posts.PostThread
import me.onvo.domain.posts.ReplyTree

/** The rows below a post in the order the reader chose, with the lines that join them. */
@Immutable
data class ReplyRows(
    val rows: ImmutableList<ReplyLine> = persistentListOf(),
    /** Loaded replies that wait behind "Show more". */
    val hidden: Int = 0,
) {
    companion object {
        /** Answers below an answer that stand open without being asked for. */
        private const val FEW = 3

        /**
         * @param limit how many answers to the post are shown.
         * @param wanted replies that are shown wherever they are, together with their branch.
         * @param turned answers whose replies the reader opened or closed.
         */
        fun of(
            thread: PostThread,
            pending: List<PendingReply> = emptyList(),
            sort: ReplySort = ReplySort.Oldest,
            limit: Int = Int.MAX_VALUE,
            wanted: Set<String> = emptySet(),
            turned: Set<String> = emptySet(),
        ): ReplyRows {
            // What is on its way to the post itself was written just now, so it stands with the newest.
            val (stored, sending) = branches(ReplyTree.of(thread, pending).rows).partition { it.first() is ReplyTree.Row.Reply }
            val ordered =
                when (sort) {
                    ReplySort.Oldest -> stored + sending
                    ReplySort.Newest -> sending.asReversed() + stored.asReversed()
                    ReplySort.Top -> stored.sortedByDescending { it.first().likes } + sending
                }
            val (shown, waiting) =
                ordered.withIndex().partition { (index, branch) ->
                    index < limit || branch.any { it.isWanted(wanted) }
                }
            return ReplyRows(
                rows = shown.flatMap { (_, branch) -> lines(branch, wanted, turned) }.toImmutableList(),
                hidden = waiting.sumOf { it.value.size },
            )
        }

        /** An answer to the post begins a branch, and everything below it belongs to it. */
        private fun branches(rows: List<ReplyTree.Row>): List<List<ReplyTree.Row>> {
            val branches = mutableListOf<MutableList<ReplyTree.Row>>()
            for (row in rows) {
                if (row.depth == 0 || branches.isEmpty()) branches += mutableListOf<ReplyTree.Row>()
                branches.last() += row
            }
            return branches
        }

        private fun lines(
            branch: List<ReplyTree.Row>,
            wanted: Set<String>,
            turned: Set<String>,
        ): List<ReplyLine> {
            val first = branch.first()
            val below = branch.drop(1)
            val opensItself = below.size <= FEW || below.any { it.isWanted(wanted) }
            val isOpen = opensItself != (first.id in turned)
            val rows = if (isOpen) branch else listOf(first)
            return rows.mapIndexed { index, row ->
                val folded = if (index == 0 && below.isNotEmpty()) ReplyLine.Below(below.size, isOpen) else null
                ReplyLine(row, rails(rows, index), folded)
            }
        }

        private fun rails(
            rows: List<ReplyTree.Row>,
            index: Int,
        ): Int {
            val next = rows.drop(index + 1)
            // A line goes on below this row while an answer of the same level is still to come.
            return (0..rows[index].depth)
                .filter { level -> next.takeWhile { it.depth > level }.any { it.depth == level + 1 } }
                .fold(0) { rails, level -> rails or (1 shl level) }
        }

        private fun ReplyTree.Row.isWanted(wanted: Set<String>) = this is ReplyTree.Row.Pending || id in wanted

        private val ReplyTree.Row.likes: Int get() = (this as? ReplyTree.Row.Reply)?.post?.counts?.likes ?: 0
    }
}

/** One row with what is drawn around it. */
@Immutable
data class ReplyLine(
    val row: ReplyTree.Row,
    /** Bit n is set when the line below the face of level n leaves this row at its lower edge. */
    val rails: Int = 0,
    /** The replies below an answer to the post. Null when there are none. */
    val below: Below? = null,
) {
    data class Below(
        val count: Int,
        val isOpen: Boolean,
    )

    val id: String get() = row.id
    val depth: Int get() = row.depth

    fun leadsDown(level: Int): Boolean = rails and (1 shl level) != 0
}
