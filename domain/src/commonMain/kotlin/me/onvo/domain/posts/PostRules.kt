package me.onvo.domain.posts

/** What this person may do with a post or a reply. The menu and TalkBack both follow it. */
data class PostPermissions(
    val canQuote: Boolean = false,
    val canShare: Boolean = false,
    val canCopyLink: Boolean = false,
    val canCopyText: Boolean = false,
    val canSeeReactions: Boolean = false,
    val canEdit: Boolean = false,
    val canRestore: Boolean = false,
    val canDelete: Boolean = false,
    val canReport: Boolean = false,
    val canHide: Boolean = false,
    val canBlock: Boolean = false,
) {
    companion object {
        /**
         * @param me the viewer's account id, null for a guest.
         * @param isOwnGuest an anonymous reply this person wrote in this session, see
         * [RepliesRepository.ownGuestReplies]. The server returns it as the guest's.
         * @param threadOwner who the post around a reply belongs to, when it is known.
         */
        fun of(
            post: Post,
            me: String?,
            isOwnGuest: Boolean = false,
            threadOwner: String? = null,
        ): PostPermissions {
            val isOwn = isOwnGuest || (me != null && post.author?.id == me)
            return PostPermissions(
                canQuote = post.canRepost,
                canShare = post.canRepost,
                canCopyLink = post.isPublic && post.postId != null,
                canCopyText = !post.body.isNullOrBlank(),
                canSeeReactions = post.counts.likes > 0 || (post.canRepost && post.counts.reposts > 0),
                canEdit = isOwn,
                canRestore = isOwn && !isOwnGuest && !post.isComment && post.question != null,
                // For a reply in somebody else's thread the server answers "done" and keeps it.
                canDelete = if (post.isComment) me != null && (isOwn || threadOwner == me) else isOwn,
                canReport = !isOwn,
                canHide = !isOwn && !post.isComment && post.postId != null,
                canBlock = !isOwn && !post.isGuestAuthor,
            )
        }
    }
}
