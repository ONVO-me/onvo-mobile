package me.onvo.domain.posts

/** News about a post that every open list has to hear. */
sealed interface PostChange {
    /** A new post or reply as the server stored it. */
    data class Arrived(
        val post: Post,
    ) : PostChange

    data class Edited(
        val messageId: String,
        val text: String,
    ) : PostChange

    /** Deleted, or no longer open to this person. */
    data class Removed(
        val postId: String,
    ) : PostChange

    data class RemovedReply(
        val messageId: String,
        val postId: String,
    ) : PostChange

    /** "Not interested". The profile, the bookmarks and the thread keep the post. */
    data class Hidden(
        val postId: String,
    ) : PostChange

    data class Shown(
        val postId: String,
    ) : PostChange

    /** Blocked: nothing of this person may stay on screen. */
    data class RemovedAuthor(
        val userId: String,
    ) : PostChange

    /** The number of direct replies of a post changed. */
    data class Replied(
        val postId: String,
        val by: Int,
    ) : PostChange

    /** The server knows something about this thread that the app does not. */
    data class ThreadChanged(
        val postId: String,
    ) : PostChange
}

/**
 * This post after a change somewhere in the app: the post itself when nothing in it is concerned,
 * null when it has to go.
 */
fun Post.after(change: PostChange): Post? = when (change) {
    is PostChange.Arrived, is PostChange.Hidden, is PostChange.Shown, is PostChange.ThreadChanged -> this

    is PostChange.Edited ->
        when (change.messageId) {
            id -> copy(body = change.text)
            quote?.id -> copy(quote = quote?.copy(body = change.text))
            else -> this
        }

    is PostChange.Removed ->
        when (change.postId) {
            postId -> null
            // The id of the quoted post stays, which draws "no longer available" in its place.
            quote?.postId -> copy(quote = null)
            else -> this
        }

    is PostChange.RemovedReply -> takeUnless { id == change.messageId }

    is PostChange.RemovedAuthor ->
        when (change.userId) {
            author?.id, repostedBy?.id, question?.author?.id -> null
            quote?.author?.id -> copy(quote = null)
            else -> this
        }

    is PostChange.Replied ->
        if (postId == change.postId && !isComment) {
            copy(counts = counts.copy(replies = (counts.replies + change.by).coerceAtLeast(0)))
        } else {
            this
        }
}
