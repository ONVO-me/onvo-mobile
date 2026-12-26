package me.onvo.upload

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.core.error.status
import me.onvo.core.state.Backoff
import me.onvo.upload.cdn.CdnException

/** Brings one checked game to its project, over whatever connection there is, and says how far it is. */
internal class GameDelivery(
    /** Makes the project. It is skipped once that worked. */
    private var create: (suspend () -> Unit)?,
    private val shipment: GameShipment,
    private val report: (GameUpload.Phase, UploadRest?) -> Unit,
    /** Returns early with true when somebody wakes it up. */
    private val nap: suspend (Duration, Channel<Unit>) -> Unit = { duration, alarm -> withTimeoutOrNull(duration) { alarm.receive() } },
) {
    private val alarm = Channel<Unit>(Channel.CONFLATED)

    /** The network is back, or the person does not want to wait. */
    fun wake() {
        alarm.trySend(Unit)
    }

    /** Can be called again after an error or a stop. */
    suspend fun send(project: String): Int {
        val pause = Backoff(first = 3.seconds, longest = 60.seconds)
        var reached = 0f
        var phase: GameUpload.Phase = if (create != null) GameUpload.Phase.Creating else GameUpload.Phase.Preparing(0f)
        try {
            while (true) {
                // An alarm from before is over.
                alarm.tryReceive()
                try {
                    create?.let {
                        it()
                        create = null
                    }
                    return shipment.send(project) { next ->
                        val visible = visible(next)
                        if (visible != phase) {
                            phase = visible
                            report(visible, null)
                        }
                    }
                } catch (error: Exception) {
                    val rest = restAfter(error) ?: throw error
                    (phase as? GameUpload.Phase.Sending)?.part?.takeIf { it > reached }?.let {
                        reached = it
                        pause.reset()
                    }
                    report(phase, rest)
                    // After some tries it only looks now and then, so a long outage does not use up
                    // the permits of an hour. The person and the network make it faster.
                    nap(if (pause.failures < QUICK_TRIES) pause.next() else LONG_REST, alarm)
                    report(phase, null)
                }
            }
        } finally {
            shipment.pause()
        }
    }

    companion object {
        private const val QUICK_TRIES = 6
        private val LONG_REST = 300.seconds

        /** In half percents. The network counts far smaller parts, and each would draw the screen again. */
        private fun visible(phase: GameUpload.Phase): GameUpload.Phase = when (phase) {
            is GameUpload.Phase.Preparing -> phase.copy(part = (phase.part * 200).toInt() / 200f)
            is GameUpload.Phase.Sending -> phase.copy(part = (phase.part * 200).toInt() / 200f)
            else -> phase
        }

        /** Trouble that goes away. A refusal does not. */
        fun restAfter(error: Throwable): UploadRest? = when (error) {
            is CdnException ->
                when (error.reason) {
                    CdnException.Reason.Offline -> UploadRest.Offline
                    CdnException.Reason.Unavailable -> UploadRest.Unavailable
                    else -> null
                }
            is ServerException -> restAfter(error.error)
            else -> null
        }

        private fun restAfter(error: AppError): UploadRest? = when {
            error.isOffline -> UploadRest.Offline
            error.status in setOf(500, 502, 504) -> UploadRest.Unavailable
            else -> null
        }
    }
}
