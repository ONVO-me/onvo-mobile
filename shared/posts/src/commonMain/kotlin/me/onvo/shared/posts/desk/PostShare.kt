package me.onvo.shared.posts.desk

import me.onvo.domain.people.Author
import me.onvo.domain.posts.Post
import me.onvo.navigation.PublicAddress
import me.onvo.navigation.ShareItem
import me.onvo.navigation.SharePerson

/**
 * The public address of a post or of one reply below it, null before the server has stored it.
 *
 * @param threadOwner the author of the post, for a reply. Without it the address goes through a
 * page that knows whose post it is.
 */
fun PublicAddress.of(
    post: Post,
    threadOwner: Author? = null,
): String? {
    val id = post.postId ?: return null
    val owner = if (post.isComment) threadOwner else post.writer
    return post(id, owner = owner?.takeUnless { it.isGuest }?.username, reply = post.id.takeIf { post.isComment })
}

/** What the share sheet shows of a post. An anonymous writer stays anonymous on every picture. */
fun PublicAddress.shareItem(
    post: Post,
    threadOwner: Author? = null,
): ShareItem? {
    val url = of(post, threadOwner) ?: return null
    val writer = post.writer
    return ShareItem(
        kind = ShareItem.Kind.Post,
        author =
            SharePerson(
                username = writer.username,
                name = writer.name,
                avatarUrl = writer.avatarUrl,
                avatarUrlLarge = writer.avatarUrlLarge,
                isVerified = writer.isVerified,
                membershipBadge = writer.membershipBadge,
                creatorBadge = writer.creatorBadge,
                badges = writer.badges,
                isGuest = writer.isGuest,
            ),
        url = url,
        text = post.body,
        question = post.question?.body,
    )
}
