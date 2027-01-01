package me.onvo.play.room

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.network.PlayEndpoint
import me.onvo.play.network.PlaySocket
import me.onvo.play.network.PlayTime
import me.onvo.play.network.durationOfMilliseconds

/**
 * Keeps the seat of a [RoomConnection]: resumes it after a loss, checks a connection that may be
 * dead, and extends the grant. Runs in the scope of the connection and ends with it.
 */
internal class RoomRecovery(
    private val connection: RoomConnection,
    private val scope: CoroutineScope,
    private val service: SeatService,
    private val handshake: SeatHandshake,
    private val time: PlayTime,
    /** How long the service keeps the seat of a lost connection. */
    private val window: Duration,
    private var url: String,
) {
    /** Single-flight recovery loop. Prevents concurrent resume() handshakes from colliding. */
    private var recoveryJob: Job? = null

    /** The pause before the next attempt. Cancelling it ends the pause. */
    private var pause: Job? = null

    /** The attempt itself: a request and a handshake. */
    private var running: Job? = null
    private var lastAttempt: Duration? = null

    /** Failed attempts since the loss, or since something changed for the better. */
    private var failures = 0

    /** Somebody asked to try at once. */
    private var isUrgent = false
    private var isProbing = false
    private var renewal: Job? = null

    // Resuming

    fun start(isUrgent: Boolean) {
        if (recoveryJob?.isActive == true) {
            if (isUrgent) hurry()
            return
        }
        lastAttempt = null
        failures = 0
        this.isUrgent = isUrgent
        recoveryJob =
            scope.launch {
                try {
                    recover()
                } finally {
                    recoveryJob = null
                }
            }
    }

    private suspend fun recover() {
        val deadline = time.now() + window
        var attempt = 0
        while (failures < delays.size || time.now() < deadline) {
            pauseBefore(attempt)
            if (connection.isStopped) return
            lastAttempt = time.now()
            attempt += 1
            failures += 1
            val running = scope.async { resume() }
            this.running = running
            try {
                running.await()
                return
            } catch (error: Exception) {
                // The end of the room cancels this coroutine. A cancelled attempt alone is a failure.
                currentCoroutineContext().ensureActive()
                // If hurry() cancelled a stuck attempt on a dead interface, retry immediately without
                // penalizing the failure budget.
                if (running.isCancelled && isUrgent) {
                    failures = maxOf(0, failures - 1)
                    continue
                }
                if (error is PlayError && isFinal(error)) return connection.finish(error.code)
            } finally {
                if (this.running === running) this.running = null
            }
        }
        connection.finish("reconnect_failed")
    }

    private suspend fun resume() {
        val ticket = service.resume()
        if (connection.isStopped) return
        url = PlayEndpoint.socket(ticket.socketUrl, url)
        val seat = handshake.take(ticket, url, 5.seconds)
        if (connection.isStopped) {
            seat.socket.close(1000, "")
            return
        }
        isUrgent = false
        connection.adopt(seat, ticket.renewAfterMs)
        connection.change { it.copy(status = RoomSnapshot.Status.Connected) }
    }

    private suspend fun pauseBefore(attempt: Int) {
        val listed = delays.getOrNull(attempt)
        val delay = if (listed != null) listed + time.random() * 100 else 3000 + time.random() * 1000
        val planned = time.now() + delay.toLong().milliseconds
        if (!isUrgent) {
            val pause = scope.launch { time.sleep(planned - time.now()) }
            this.pause = pause
            pause.join()
            this.pause = null
        }
        // The window can be over after a sleep, but the network needs a moment to come back.
        if (time.now() > planned + oversleep) failures = 0
        if (!isUrgent) return
        lastAttempt?.let {
            // Not registered as a pause, so another call cannot shorten it.
            time.sleep(minOf(planned, it + spacing) - time.now())
        }
        isUrgent = false
    }

    // Waking up

    /**
     * The network path changed or the app came back. A live connection is only checked. A dead one
     * is resumed at once, without waiting for the system to notice it.
     */
    suspend fun wakeUp() {
        if (connection.isStopped) return
        val socket = connection.socket ?: return hurry()
        if (isProbing) return
        isProbing = true
        val isAlive =
            try {
                answersPing(socket)
            } finally {
                isProbing = false
            }
        if (isAlive || connection.isStopped) return
        if (connection.socket === socket) {
            connection.connectionLost(resumeNow = true)
        } else if (connection.socket == null) {
            hurry()
        }
    }

    /** Whatever changed deserves a full set of attempts, also at the end of the window. */
    private fun hurry() {
        failures = 0
        isUrgent = true
        pause?.cancel()
        // A request that started on the old path may hang there until its own time limit.
        val last = lastAttempt
        if (last != null && time.now() - last >= stuck) running?.cancel()
    }

    private suspend fun answersPing(socket: PlaySocket): Boolean {
        val answer = CompletableDeferred<Boolean>()
        val limit =
            scope.launch {
                time.sleep(probeLimit)
                answer.complete(false)
            }
        try {
            socket.ping { answer.complete(it) }
            return answer.await()
        } finally {
            limit.cancel()
        }
    }

    // Renewal

    /** The service gives a grant for a limited time and says when to extend it. */
    fun scheduleRenewal(milliseconds: Double?) {
        cancelRenewal()
        val delay = durationOfMilliseconds(milliseconds) ?: return
        if (delay == Duration.ZERO || connection.isStopped) return
        renewal =
            scope.launch {
                time.sleep(maxOf(1.seconds, delay))
                renew()
            }
    }

    fun cancelRenewal() {
        renewal?.cancel()
        renewal = null
    }

    /** A lost connection cancels this, because resuming brings a new date. */
    private suspend fun renew() {
        val current = connection.socket ?: return
        val next =
            try {
                service.renew()
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                if (connection.socket !== current || connection.isStopped) return
                if (error is PlayError && error.status in listOf(401, 403, 404, 409)) return connection.finish(error.code)
                10_000 + time.random() * 3000
            }
        currentCoroutineContext().ensureActive()
        if (connection.socket !== current || connection.isStopped) return
        scheduleRenewal(next)
    }

    companion object {
        /** Milliseconds before each of the first attempts. */
        val delays = listOf(150, 400, 900, 1800, 2500, 3200, 3500)

        /** Early attempts keep this distance, however often the network changes. */
        private val spacing = 1.seconds

        /** A healthy path answers a ping well within this. */
        private val probeLimit = 2.seconds

        /** An attempt that takes this long is given up when something changed. */
        private val stuck = 2.seconds

        /** A pause that ends this late was stretched by the device sleeping. */
        private val oversleep = 5.seconds

        private val passing =
            setOf("offline", "connection_lost", "timeout", "worker_unavailable", "checkpoint_unavailable", "service_unavailable")

        /**
         * A room can take a moment to move to another server, so failures of the service and of the
         * network are tried again. A refusal, such as a ban, is an answer.
         */
        internal fun isFinal(error: PlayError): Boolean {
            val status = error.status
            if (status == 408 || status == 429 || status in 500..599) return false
            return error.code !in passing
        }
    }
}
