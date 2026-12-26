package me.onvo.domain.posts

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

/** One page of a post with its replies, the oldest first. The first page holds the post itself. */
data class ThreadPage(
    val messages: ImmutableList<Post>,
    val next: String? = null,
)

/** A post, the question it answers, and the replies that are loaded. */
data class PostThread(
    val postId: String,
    val post: Post,
    val question: Post.Question? = post.question,
    /** In the order of the server. [ReplyTree] puts them in reading order. */
    val replies: ImmutableList<Post> = persistentListOf(),
) {
    /**
     * Adds a later page. A deep link and a later page can overlap, and replies that are loaded
     * already may hold local edits, so those win.
     */
    fun merge(page: List<Post>): PostThread {
        val known = replies.mapTo(hashSetOf(post.id)) { it.id }
        question?.let { known += it.id }
        val additions = page.filter { it.postId == postId && it.isComment && known.add(it.id) }
        if (additions.isEmpty()) return this
        return copy(replies = (replies + additions).sortedBy { it.order }.toImmutableList())
    }

    /**
     * The newest first page over what is on screen. Replies of later pages stay. A reply that
     * belongs on this page and is not there was deleted.
     *
     * @param isWhole there is no page after this one.
     */
    fun refreshed(
        page: PostThread,
        isWhole: Boolean,
    ): PostThread {
        if (isWhole) return page
        val end = page.replies.maxOfOrNull { it.order } ?: 0
        return page.merge(replies.filter { it.order > end })
    }

    /** This thread after a change somewhere in the app. Null when its post has to go. */
    fun after(change: PostChange): PostThread? {
        val next = post.after(change) ?: return null
        var rows = replies.mapNotNull { it.after(change) }
        when (change) {
            is PostChange.RemovedReply -> {
                val parent = replies.firstOrNull { it.id == change.messageId }?.parentId
                rows = rows.map { if (it.id == parent) it.withReplies(-1) else it }
            }

            is PostChange.Arrived -> {
                val new = change.post
                if (new.postId == postId && new.isComment && replies.none { it.id == new.id }) {
                    rows = rows.map { if (it.id == new.parentId) it.withReplies(1) else it } + new
                }
            }

            else -> Unit
        }
        return copy(post = next, replies = rows.toImmutableList())
    }

    companion object {
        /** A card from a feed as the beginning of its thread. */
        fun of(post: Post): PostThread = PostThread(postId = post.postId ?: post.id, post = post)

        /** Null when the page does not hold the post, which means that it is gone. */
        fun of(messages: List<Post>): PostThread? {
            val post = messages.firstOrNull { !it.isComment && it.postId != null } ?: return null
            val known = hashSetOf(post.id)
            post.question?.let { known += it.id }
            val replies = messages.filter { it.postId == post.postId && it.isComment && known.add(it.id) }
            return PostThread(postId = post.postId ?: post.id, post = post, replies = replies.toImmutableList())
        }
    }
}

private fun Post.withReplies(change: Int): Post = copy(counts = counts.copy(replies = (counts.replies + change).coerceAtLeast(0)))

/** The server orders replies by their number. */
internal val Post.order: Long get() = id.toLongOrNull() ?: Long.MAX_VALUE
