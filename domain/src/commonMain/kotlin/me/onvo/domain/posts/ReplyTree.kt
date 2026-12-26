package me.onvo.domain.posts

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

/** The rows below a post: stored replies and those on their way, in reading order. */
data class ReplyTree(
    val rows: ImmutableList<Row>,
    /** Loaded replies that wait behind "Show more". */
    val hidden: Int,
) {
    sealed interface Row {
        val id: String

        /** 0 for an answer to the post, 1 and 2 for answers below it. */
        val depth: Int

        data class Reply(
            val post: Post,
            override val depth: Int,
        ) : Row {
            override val id: String get() = post.id
        }

        data class Pending(
            val reply: PendingReply,
            override val depth: Int,
        ) : Row {
            override val id: String get() = reply.id
        }
    }

    companion object {
        private const val DEEPEST = 2

        /**
         * @param limit how many answers to the post are shown, each with everything below it.
         * @param wanted replies that are shown wherever they are, together with their branch.
         */
        fun of(
            thread: PostThread,
            pending: List<PendingReply> = emptyList(),
            limit: Int = Int.MAX_VALUE,
            wanted: Set<String> = emptySet(),
        ): ReplyTree {
            val drafts = pending.groupBy { it.parentId }
            val known = hashSetOf<String>()
            val branches = mutableListOf<MutableList<Row>>()
            for ((post, depth) in thread.sortedReplies()) {
                known += post.id
                if (depth == 0 || branches.isEmpty()) branches += mutableListOf<Row>()
                branches.last() += Row.Reply(post, depth)
                drafts[post.id].orEmpty().forEach { branches.last() += Row.Pending(it, minOf(DEEPEST, depth + 1)) }
            }
            val (shown, waiting) =
                branches.withIndex().partition { (index, branch) ->
                    index < limit || branch.any { it is Row.Pending || it.id in wanted }
                }
            // An answer to the post, or to a reply that is gone meanwhile, stands at the end.
            val loose = pending.filter { it.parentId !in known }.map { Row.Pending(it, 0) }
            return ReplyTree(
                rows = (shown.flatMap { it.value } + loose).toImmutableList(),
                hidden = waiting.sumOf { it.value.size },
            )
        }

        /** Oldest first on every level. */
        private fun PostThread.sortedReplies(): List<Pair<Post, Int>> {
            val sorted = replies.sortedWith(compareBy<Post> { it.createdAt }.thenBy { it.order })
            val ids = sorted.mapTo(hashSetOf()) { it.id }
            // A reply whose parent is gone moves up to the first level.
            val children = sorted.groupBy { reply -> reply.parentId?.takeIf { it in ids } ?: post.id }
            val seen = hashSetOf<String>()
            val ordered = mutableListOf<Pair<Post, Int>>()

            // With a stack of its own, so that a deep conversation can not exhaust the real one.
            fun visit(start: Post) {
                val stack = ArrayDeque(listOf(start to 0))
                while (stack.isNotEmpty()) {
                    val (reply, depth) = stack.removeLast()
                    if (!seen.add(reply.id)) continue
                    ordered += reply to depth
                    children[reply.id].orEmpty().asReversed().forEach { stack.addLast(it to minOf(DEEPEST, depth + 1)) }
                }
            }
            children[post.id].orEmpty().forEach(::visit)
            // Replies that answer each other in a circle have no beginning.
            sorted.filter { it.id !in seen }.forEach(::visit)
            return ordered
        }
    }
}
