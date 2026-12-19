package me.onvo.presentation.feature.stories

import me.onvo.domain.repository.StoryComment

/**
 * Optimistic in-flight story comment before the server confirms it.
 */
data class PendingStoryComment(
    val id: String,
    val body: String,
    val parentId: String? = null,
    val isAnonymous: Boolean = false,
    val failed: Boolean = false,
)

/**
 * Flattened render row for [StoryCommentsSheet] with visual nesting depth.
 */
sealed interface StoryCommentRenderItem {
    val key: String
    val depth: Int

    /** Visual indentation level capped at 3 (matches iOS `min(depth, 3) * 22pt`). */
    val visualDepth: Int
        get() = depth.coerceAtMost(MAX_VISUAL_DEPTH)

    data class Confirmed(
        val comment: StoryComment,
        override val depth: Int,
    ) : StoryCommentRenderItem {
        override val key: String = "c-${comment.id}"
    }

    data class Pending(
        val pending: PendingStoryComment,
        override val depth: Int,
    ) : StoryCommentRenderItem {
        override val key: String = "p-${pending.id}"
    }

    companion object {
        const val MAX_VISUAL_DEPTH = 3
    }
}

/**
 * Flatten the nested comment tree with pending replies nested directly under their parent
 * comment at `depth + 1` (and top-level pending comments placed last at depth 0).
 *
 * Cycle-safe via [visited] set.
 */
fun flattenStoryComments(
    comments: List<StoryComment>,
    pending: List<PendingStoryComment>,
): List<StoryCommentRenderItem> {
    val out = ArrayList<StoryCommentRenderItem>(comments.size + pending.size)
    val visited = HashSet<String>()
    val placedPending = HashSet<String>()

    fun walk(list: List<StoryComment>, depth: Int) {
        for (comment in list) {
            if (!visited.add(comment.id)) continue
            out += StoryCommentRenderItem.Confirmed(comment, depth)
            walk(comment.replies, depth + 1)
            for (p in pending) {
                if (p.parentId == comment.id && placedPending.add(p.id)) {
                    out += StoryCommentRenderItem.Pending(p, depth + 1)
                }
            }
        }
    }

    walk(comments, 0)
    for (p in pending) {
        if (placedPending.add(p.id)) {
            out += StoryCommentRenderItem.Pending(p, 0)
        }
    }
    return out
}

/**
 * Count all comments including nested replies recursively (cycle-safe).
 */
fun countStoryComments(comments: List<StoryComment>): Int {
    val visited = HashSet<String>()
    fun walk(list: List<StoryComment>): Int {
        var total = 0
        for (c in list) {
            if (!visited.add(c.id)) continue
            total += 1 + walk(c.replies)
        }
        return total
    }
    return walk(comments)
}
