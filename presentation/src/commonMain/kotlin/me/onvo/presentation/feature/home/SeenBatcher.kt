package me.onvo.presentation.feature.home

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import me.onvo.domain.feature.feed.PostInteractionStore

/**
 * Batches visible feed post IDs for the backend seen + impression ranking pipeline.
 *
 * Parity with iOS `TimelineModel` seen batching, plus fixes for plan §2.9 bug #22:
 * - Auto-flushes once [BATCH_THRESHOLD] (8) unique unseen IDs accumulate.
 * - Flushes remaining pending IDs on screen leave ([flush]) and ViewModel disposal ([flushOnDispose]).
 * - Resets both [flushedSeen] and [pendingSeen] on pull-to-refresh ([resetOnRefresh]) so refreshed
 *   posts can be re-recorded as seen.
 * - Guards against session switches via [PostInteractionStore.sessionVersion].
 */
class SeenBatcher(
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
    private val store: PostInteractionStore,
    private val sendBatch: suspend (List<String>) -> Unit,
) {
    private val pendingSeen = linkedSetOf<String>()
    private val flushedSeen = mutableSetOf<String>()
    private var sessionVersion: Long = store.sessionVersion

    fun onCardAppeared(postId: String) {
        if (sessionVersion != store.sessionVersion) {
            clear()
            sessionVersion = store.sessionVersion
        }
        val id = postId.trim()
        if (id.isEmpty() || id in flushedSeen || id in pendingSeen) return
        pendingSeen.add(id)
        if (pendingSeen.size >= BATCH_THRESHOLD) {
            flush()
        }
    }

    fun flush() {
        val ids = drainPending() ?: return
        val session = sessionVersion
        scope.launch(ioDispatcher) {
            if (session != store.sessionVersion) return@launch
            runCatching { sendBatch(ids) }
        }
    }

    /**
     * Flushes any buffered IDs when the owning ViewModel is cleared (after `viewModelScope` begins
     * cancellation). Uses a short-lived independent scope on [ioDispatcher] that completes once the
     * single flush returns.
     */
    fun flushOnDispose() {
        val ids = drainPending() ?: return
        val session = sessionVersion
        val disposeScope = CoroutineScope(SupervisorJob() + ioDispatcher)
        disposeScope.launch {
            if (session != store.sessionVersion) return@launch
            runCatching { sendBatch(ids) }
        }
    }

    /** Clears both flushed and pending sets so refreshed cards are tracked fresh. */
    fun resetOnRefresh() {
        pendingSeen.clear()
        flushedSeen.clear()
    }

    fun clear() {
        pendingSeen.clear()
        flushedSeen.clear()
    }

    private fun drainPending(): List<String>? {
        if (sessionVersion != store.sessionVersion) {
            clear()
            sessionVersion = store.sessionVersion
            return null
        }
        if (pendingSeen.isEmpty()) return null
        val ids = pendingSeen.toList()
        pendingSeen.clear()
        flushedSeen.addAll(ids)
        return ids
    }

    companion object {
        const val BATCH_THRESHOLD: Int = 8
    }
}
