package me.onvo.domain.posts

import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentMapOf

enum class EngagementKind { Like, Save, Repost }

operator fun Post.Viewer.get(kind: EngagementKind): Boolean = when (kind) {
    EngagementKind.Like -> liked
    EngagementKind.Save -> bookmarked
    EngagementKind.Repost -> reposted
}

operator fun Post.Counts.get(kind: EngagementKind): Int = when (kind) {
    EngagementKind.Like -> likes
    EngagementKind.Save -> bookmarks
    EngagementKind.Repost -> reposts
}

/**
 * Likes, saves and reposts this person changed in this session. Every screen draws its own loaded
 * post through this, so a tap in a thread shows in the feed, on the profile and in the bookmarks.
 */
data class Engagements(
    private val wanted: PersistentMap<Key, Boolean> = persistentMapOf(),
) {
    data class Key(
        val messageId: String,
        val kind: EngagementKind,
    )

    fun isOn(
        kind: EngagementKind,
        post: Post,
    ): Boolean = wanted[Key(post.id, kind)] ?: post.viewer[kind]

    /** The loaded number, corrected by the viewer's own change. */
    fun count(
        kind: EngagementKind,
        post: Post,
    ): Int {
        val now = isOn(kind, post)
        val change =
            if (now == post.viewer[kind]) {
                0
            } else if (now) {
                1
            } else {
                -1
            }
        return (post.counts[kind] + change).coerceAtLeast(0)
    }

    /** The post as it has to be drawn. The same instance when nothing differs. */
    fun applyTo(post: Post): Post {
        if (EngagementKind.entries.all { isOn(it, post) == post.viewer[it] }) return post
        return post.copy(
            viewer =
                Post.Viewer(
                    liked = isOn(EngagementKind.Like, post),
                    bookmarked = isOn(EngagementKind.Save, post),
                    reposted = isOn(EngagementKind.Repost, post),
                ),
            counts =
                post.counts.copy(
                    likes = count(EngagementKind.Like, post),
                    bookmarks = count(EngagementKind.Save, post),
                    reposts = count(EngagementKind.Repost, post),
                ),
        )
    }

    fun with(
        key: Key,
        isOn: Boolean,
    ): Engagements = Engagements(wanted.put(key, isOn))
}
