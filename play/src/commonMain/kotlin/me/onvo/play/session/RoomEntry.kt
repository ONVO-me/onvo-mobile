package me.onvo.play.session

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * One try to enter a room. The service reports progress from its own threads, and [isActive]
 * tells on any of them whether anybody still waits for it.
 */
internal class RoomEntry(
    scope: CoroutineScope,
    work: suspend (RoomEntry) -> Unit,
) {
    private val job: Job = scope.launch(start = CoroutineStart.LAZY) { work(this@RoomEntry) }

    val isActive: Boolean get() = job.isActive

    fun start() {
        job.start()
    }

    suspend fun join() = job.join()

    fun cancel() = job.cancel()
}
