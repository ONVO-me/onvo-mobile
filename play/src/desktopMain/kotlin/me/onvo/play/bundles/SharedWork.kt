package me.onvo.play.bundles

import java.util.concurrent.CopyOnWriteArraySet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.onvo.play.contract.PlayError

/** Work on one game and everybody who waits for it. */
internal class SharedWork<Content : GameContent?>(
    /** It keeps to stricter rules than work a player waits for. */
    val isAhead: Boolean,
) {
    lateinit var result: Deferred<Content>

    /** Held here until the last one who waits has a hold of his own. Guarded by the lock of the works. */
    var content: Content? = null
    var waiters = 0

    /** Somebody wants to play the game, also when the work began ahead of time. */
    @Volatile
    var isWanted = !isAhead

    val isActive: Boolean get() = result.isActive

    private val listeners = CopyOnWriteArraySet<Listener>()
    private var fraction = 0.0

    class Listener(
        val progress: (Double) -> Unit,
    )

    /** Tells a newcomer how far it is. */
    @Synchronized
    fun add(listener: Listener) {
        listeners += listener
        if (fraction > 0) listener.progress(fraction)
    }

    fun remove(listener: Listener) {
        listeners -= listener
    }

    /** Small steps are not worth a screen update, and a second source must not move the bar back. */
    @Synchronized
    fun report(value: Double) {
        if (value <= fraction || value < minOf(1.0, fraction + 0.01)) return
        fraction = value
        for (listener in listeners) listener.progress(value)
    }
}

/**
 * Work by key that is done once for everybody who asks for it meanwhile.
 * @param state guards the works, together with whatever else its owner keeps under it.
 */
internal class SharedWorks<Content : GameContent?>(
    private val scope: CoroutineScope,
    private val state: Mutex,
) {
    private val works = HashMap<String, SharedWork<Content>>()

    /** Read it with the lock. */
    val keys: Set<String> get() = works.keys

    /**
     * Waits for the work that already runs for this key, or starts it. A caller that gives up only
     * stops the work when nobody else waits for it.
     */
    suspend fun join(
        key: String,
        isAhead: Boolean,
        progress: (Double) -> Unit = {},
        begin: suspend (SharedWork<Content>) -> Content,
    ): Content {
        val listener = SharedWork.Listener(progress)
        while (true) {
            val work = state.withLock { (works[key] ?: start(key, isAhead, begin)).also { it.waiters += 1 } }
            try {
                if (!isAhead) work.isWanted = true
                work.add(listener)
                val content = work.result.await()
                @Suppress("UNCHECKED_CAST")
                return content?.shared() as Content
            } catch (error: PlayError) {
                // It may have stopped because the game is large or the Wi-Fi is gone. Neither
                // matters to somebody who waits for it.
                if (isAhead || !work.isAhead) throw error
                currentCoroutineContext().ensureActive()
            } finally {
                work.remove(listener)
                withContext(NonCancellable) { leave(key, work) }
            }
        }
    }

    private fun start(
        key: String,
        isAhead: Boolean,
        begin: suspend (SharedWork<Content>) -> Content,
    ): SharedWork<Content> {
        val work = SharedWork<Content>(isAhead)
        works[key] = work
        work.result =
            scope.async(start = CoroutineStart.LAZY) {
                try {
                    val content = begin(work)
                    withContext(NonCancellable) {
                        state.withLock { if (work.waiters > 0) work.content = content else content?.close() }
                    }
                    content
                } finally {
                    // Whoever comes from now on starts anew.
                    withContext(NonCancellable) { state.withLock { works.remove(key, work) } }
                }
            }
        work.result.start()
        return work
    }

    private suspend fun leave(
        key: String,
        work: SharedWork<Content>,
    ) = state.withLock {
        work.waiters -= 1
        if (work.waiters == 0) {
            works.remove(key, work)
            work.result.cancel()
            work.content?.close()
            work.content = null
        }
    }
}
