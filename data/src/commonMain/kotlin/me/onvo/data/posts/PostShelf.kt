package me.onvo.data.posts

import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.mutate
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostChange
import me.onvo.domain.posts.after

/** Posts that were seen in this login, by thread, so that a thread opens with its post. */
internal class PostShelf(
    private val size: Int = 200,
) {
    private val shelf = MutableStateFlow<PersistentMap<String, Post>>(persistentMapOf())
    val posts: StateFlow<Map<String, Post>> = shelf.asStateFlow()

    fun remember(posts: List<Post>) {
        val roots = posts.filter { !it.isComment && !it.postId.isNullOrEmpty() }
        if (roots.isEmpty()) return
        shelf.update { known ->
            known.mutate { all ->
                for (post in roots) {
                    val id = post.postId ?: continue
                    // The map keeps the order of insertion, so the newest has to go in again.
                    all.remove(id)
                    // Who reposted it belongs to a row of a feed and not to the post.
                    all[id] = post.copy(repostedBy = null)
                }
                while (all.size > size) all.remove(all.keys.first())
            }
        }
    }

    fun apply(change: PostChange) = shelf.update { known ->
        known.mutate { all ->
            for ((id, post) in known) {
                val next = post.after(change)
                if (next == null) {
                    all.remove(id)
                } else if (next != post) {
                    all[id] = next
                }
            }
        }
    }

    fun clear() {
        shelf.value = persistentMapOf()
    }
}
