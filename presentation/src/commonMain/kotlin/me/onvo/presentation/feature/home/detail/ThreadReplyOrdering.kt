package me.onvo.presentation.feature.home.detail

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toPersistentList
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostThread

/**
 * Iterative, cycle-safe DFS ordering of a thread's replies capped at nesting depth 2,
 * with optimistic [PendingReply] entries interleaved directly under their target parent.
 *
 * Mirrors `Thread.orderedReplies()` (`Thread.swift`) and `ThreadDetailView.replyEntries(_:)`
 * (`ThreadDetailView.swift`).
 */
internal fun buildReplyEntries(
    thread: PostThread,
    pending: List<PendingReply>,
): ImmutableList<ReplyEntry> {
    val orderedConfirmed = orderRepliesDepthCapped(rootId = thread.root.id, replies = thread.replies)
    val pendingByParent = pending.groupBy { it.parentMessageId ?: thread.root.id }
    val out = ArrayList<ReplyEntry>(orderedConfirmed.size + pending.size)

    for ((reply, depth) in orderedConfirmed) {
        out.add(ReplyEntry.Confirmed(post = reply, depth = depth))
        val childDrafts = pendingByParent[reply.id].orEmpty()
        for (draft in childDrafts) {
            out.add(ReplyEntry.Pending(pending = draft, depth = minOf(2, depth + 1)))
        }
    }

    val replyIds = thread.replies.mapTo(HashSet(thread.replies.size)) { it.id }
    for (draft in pending) {
        val parent = draft.parentMessageId ?: thread.root.id
        if (parent !in replyIds) {
            out.add(ReplyEntry.Pending(pending = draft, depth = 0))
        }
    }

    return out.toPersistentList()
}

internal fun orderRepliesDepthCapped(
    rootId: String,
    replies: List<Post>,
): List<Pair<Post, Int>> {
    if (replies.isEmpty()) return emptyList()

    val replyIds = replies.mapTo(HashSet(replies.size)) { it.id }
    val children = LinkedHashMap<String, MutableList<Post>>()
    for (reply in replies) {
        val parent = reply.replyToId?.takeIf { it in replyIds } ?: rootId
        children.getOrPut(parent) { mutableListOf() }.add(reply)
    }

    val seen = HashSet<String>(replies.size)
    val ordered = ArrayList<Pair<Post, Int>>(replies.size)
    val stack = ArrayDeque<Pair<Post, Int>>()

    fun visit(start: Post) {
        stack.addLast(start to 0)
        while (stack.isNotEmpty()) {
            val (reply, depth) = stack.removeLast()
            if (!seen.add(reply.id)) continue
            ordered.add(reply to depth)
            val directChildren = children[reply.id] ?: continue
            for (index in directChildren.lastIndex downTo 0) {
                stack.addLast(directChildren[index] to minOf(2, depth + 1))
            }
        }
    }

    for (top in children[rootId].orEmpty()) {
        visit(top)
    }
    for (leftover in replies) {
        if (leftover.id !in seen) {
            visit(leftover)
        }
    }

    return ordered
}
