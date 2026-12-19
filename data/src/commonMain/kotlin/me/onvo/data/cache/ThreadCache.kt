package me.onvo.data.cache

import me.onvo.domain.session.SessionScopedCache

/**
 * In-memory FIFO cache remembering `postId -> answerMessageId` (cap [MAX_ENTRIES] = 80).
 *
 * Mirrors iOS `ThreadCache.swift`: cleared on logout ([SessionScopedCache]) and on any
 * follow/block/relationship change ([onRelationshipChanged]). Never renders a post directly
 * before checking server access.
 */
class ThreadCache(
    private val maxEntries: Int = MAX_ENTRIES,
) : SessionScopedCache {
    private val store = LinkedHashMap<String, String>()

    fun put(
        postId: String,
        answerMessageId: String,
        isRoot: Boolean = true,
    ) {
        if (postId.isBlank() || answerMessageId.isBlank() || !isRoot) return
        store[postId] = answerMessageId
        while (store.size > maxEntries) {
            val oldestKey = store.keys.firstOrNull() ?: break
            store.remove(oldestKey)
        }
    }

    fun answerId(postId: String): String? = store[postId]

    fun remove(postId: String) {
        store.remove(postId)
    }

    fun clear() {
        store.clear()
    }

    fun onRelationshipChanged() {
        clear()
    }

    override fun clearSession() {
        clear()
    }

    val size: Int
        get() = store.size

    companion object {
        const val MAX_ENTRIES: Int = 80
    }
}
